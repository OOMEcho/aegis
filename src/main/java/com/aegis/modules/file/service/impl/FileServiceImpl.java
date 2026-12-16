package com.aegis.modules.file.service.impl;

import cn.hutool.core.io.FileUtil;
import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.SecureUtil;
import com.aegis.common.constant.FileConstants;
import com.aegis.common.domain.vo.PageVO;
import com.aegis.common.exception.BusinessException;
import com.aegis.common.file.FileStorageServiceFactory;
import com.aegis.common.file.StoragePlatform;
import com.aegis.common.file.config.FileUploadProperties;
import com.aegis.common.file.service.FileStorageService;
import com.aegis.modules.file.domain.dto.FileMetadataPageDTO;
import com.aegis.modules.file.domain.dto.PresignedUploadCompleteDTO;
import com.aegis.modules.file.domain.entity.FileMetadata;
import com.aegis.modules.file.domain.vo.BatchUploadResult;
import com.aegis.modules.file.mapper.FileMetadataMapper;
import com.aegis.modules.file.service.FileService;
import com.aegis.utils.PageUtils;
import com.aegis.utils.RedisUtils;
import com.aegis.utils.ResponseUtils;
import com.aegis.utils.SecurityUtils;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.ObjectUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.net.URLConnection;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.TimeUnit;
import javax.servlet.ServletOutputStream;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

/**
 * 文件服务业务实现层
 *
 * @author xuesong.lei
 * @since 2025-09-13
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FileServiceImpl implements FileService {

    private static final String PRESIGNED_UPLOAD = "file:presigned:upload:";

    private final FileStorageServiceFactory fileStorageServiceFactory;

    private final RedisUtils redisUtils;

    private final PlatformTransactionManager transactionManager;

    private final FileMetadataMapper fileMetadataMapper;

    private final FileUploadProperties fileUploadProperties;

    @Value("${file.upload.local.path}")
    private String basePath;

    @Value("${file.upload.local.secret-key}")
    private String secretKey;

    @Override
    public PageVO<FileMetadata> pageList(FileMetadataPageDTO dto) {
        LambdaQueryWrapper<FileMetadata> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.like(StrUtil.isNotBlank(dto.getOriginalFileName()), FileMetadata::getOriginalFileName, dto.getOriginalFileName())
                .eq(StrUtil.isNotBlank(dto.getPlatform()), FileMetadata::getPlatform, dto.getPlatform())
                .like(StrUtil.isNotBlank(dto.getContentType()), FileMetadata::getContentType, dto.getContentType())
                .orderByDesc(FileMetadata::getUploadTime);

        return PageUtils.of(dto).pagingAndConvert(fileMetadataMapper, queryWrapper, metadata -> {
            populateAccessUrl(metadata);
            return metadata;
        });
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public FileMetadata uploadFile(MultipartFile file, String directory) {
        return uploadToDefaultStorage(file, directory);
    }

    /**
     * 使用默认存储平台上传文件，由单文件入口或批量上传的独立事务负责回滚
     *
     * @param file 上传文件
     * @param directory 存储目录
     * @return 文件元数据
     */
    private FileMetadata uploadToDefaultStorage(MultipartFile file, String directory) {
        FileStorageService storageService = fileStorageServiceFactory.getFileStorageService();
        FileMetadata result = storageService.upload(file, directory);
        populateAccessUrl(result);
        log.info("文件上传成功: {}", result.getFileName());
        return result;
    }

    @Override
    public List<BatchUploadResult> uploadBatchFiles(MultipartFile[] files, String directory) {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        transaction.setPropagationBehavior(TransactionTemplate.PROPAGATION_REQUIRES_NEW);
        List<BatchUploadResult> results = new ArrayList<>();
        for (MultipartFile file : files) {
            try {
                FileMetadata metadata = transaction.execute(status -> uploadToDefaultStorage(file, directory));
                results.add(new BatchUploadResult(file.getOriginalFilename(), metadata, null));
            } catch (RuntimeException ex) {
                log.warn("批量上传中单个文件失败", ex);
                String message = ex instanceof BusinessException ? ex.getMessage() : "文件上传失败，请重试";
                results.add(new BatchUploadResult(file.getOriginalFilename(), null, message));
            }
        }
        return results;
    }

    @Override
    public void download(String filePath, HttpServletResponse response) {
        FileMetadata fileMetadata = getMetadataByFilePath(filePath);
        FileStorageService storageService = resolveStorageService(fileMetadata.getPlatform());

        final String fileName = fileMetadata.getOriginalFileName();

        ResponseUtils.setFileDownloadHeader(response, fileName);

        try (InputStream inputStream = storageService.download(fileMetadata.getFilePath()); ServletOutputStream outputStream = response.getOutputStream()) {

            byte[] buffer = new byte[8192];
            int bytesRead;
            while ((bytesRead = inputStream.read(buffer)) != -1) {
                outputStream.write(buffer, 0, bytesRead);
            }

            outputStream.flush();
        } catch (Exception e) {
            log.error("文件下载失败->{}", e.getMessage());
            throw new BusinessException("文件下载失败");
        }
    }

    @Override
    public void localDownload(HttpServletRequest request, HttpServletResponse response) {
        String uri = request.getRequestURI();
        String token = request.getParameter("token");
        String expires = request.getParameter("expires");

        // 检查过期时间
        long now = System.currentTimeMillis();
        long expiresTime;
        try {
            expiresTime = Long.parseLong(expires);
        } catch (NumberFormatException e) {
            throw new BusinessException("无效链接");
        }
        if (expiresTime < now) {
            throw new BusinessException("链接已过期");
        }

        // 检查签名
        String filePath = basePath + uri.replace("/file/localDownload", "");
        String expectedToken = SecureUtil.hmacSha256(secretKey).digestHex(filePath + expires);
        if (!expectedToken.equals(token)) {
            throw new BusinessException("无效链接");
        }

        FileMetadata fileMetadata = getMetadataByFilePath(filePath);
        if (!StoragePlatform.LOCAL.name().equals(fileMetadata.getPlatform())) {
            throw new BusinessException("无效链接");
        }

        FileStorageService storageService = resolveStorageService(fileMetadata.getPlatform());
        final String fileName = fileMetadata.getOriginalFileName();

        ResponseUtils.setFileDownloadHeader(response, fileName);

        try (InputStream inputStream = storageService.download(fileMetadata.getFilePath());
             ServletOutputStream outputStream = response.getOutputStream()) {

            byte[] buffer = new byte[8192];
            int bytesRead;
            while ((bytesRead = inputStream.read(buffer)) != -1) {
                outputStream.write(buffer, 0, bytesRead);
            }

            outputStream.flush();
        } catch (Exception e) {
            log.error("本地文件临时下载失败->{}", e.getMessage());
            throw new BusinessException("文件下载失败");
        }
    }

    @Override
    public void preview(Long id, HttpServletResponse response) {
        if (ObjectUtils.isNull(id)) {
            throw new BusinessException("无效链接");
        }

        FileMetadata fileMetadata = fileMetadataMapper.selectById(id);
        if (ObjectUtils.isNull(fileMetadata)) {
            throw new BusinessException("文件不存在");
        }

        // CDN 和流式预览使用同样的图片类型限制
        String suffix = FileConstants.normalizeExtension(fileMetadata.getSuffix());
        String contentType = FileConstants.getImageContentType(suffix);
        if (StrUtil.isBlank(contentType)) {
            throw new BusinessException("不支持预览的文件类型");
        }

        String cdnAccessUrl = buildCdnAccessUrl(fileMetadata);
        if (StrUtil.isNotBlank(cdnAccessUrl)) {
            try {
                response.sendRedirect(cdnAccessUrl);
                return;
            } catch (Exception e) {
                log.warn("预览重定向到CDN失败，回退流式输出, id={}", id, e);
            }
        }

        StoragePlatform platform;
        try {
            platform = StoragePlatform.valueOf(fileMetadata.getPlatform());
        } catch (Exception e) {
            throw new BusinessException("文件存储平台不支持");
        }

        FileStorageService storageService = fileStorageServiceFactory.getFileStorageService(platform);

        response.setContentType(contentType);
        response.setHeader("Cache-Control", "public, max-age=3600");

        try (InputStream inputStream = storageService.download(fileMetadata.getFilePath()); ServletOutputStream outputStream = response.getOutputStream()) {

            byte[] buffer = new byte[8192];
            int bytesRead;
            while ((bytesRead = inputStream.read(buffer)) != -1) {
                outputStream.write(buffer, 0, bytesRead);
            }
            outputStream.flush();
        } catch (Exception e) {
            log.error("文件预览失败->{}", e.getMessage());
            throw new BusinessException("文件预览失败");
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public FileMetadata uploadFileWithPlatform(StoragePlatform platform, MultipartFile file, String directory) {
        FileStorageService storageService = fileStorageServiceFactory.getFileStorageService(platform);
        FileMetadata result = storageService.upload(file, directory);
        populateAccessUrl(result);
        log.info("文件上传成功到{}: {}", platform.getDescription(), result.getFileName());
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String deleteFile(String filePath) {
        FileMetadata fileMetadata = getMetadataByFilePath(filePath);
        if (fileMetadataMapper.enqueueDelete(fileMetadata.getId()) != 1) {
            throw new BusinessException("文件已删除");
        }
        return fileMetadata.getFilePath();
    }

    @Override
    public Map<String, String> getPresignedUploadUrl(String fileName, String directory) {
        FileStorageService storageService = fileStorageServiceFactory.getFileStorageService();

        String filePath = buildFilePath(directory, fileName);
        Duration expiration = Duration.ofMinutes(10); // 10分钟过期

        // 签名端和浏览器上传使用同一个 Content-Type，避免对象存储拒绝签名
        String imageType = FileConstants.getImageContentType(FileUtil.extName(fileName));
        String contentType = imageType != null ? imageType
                : StrUtil.blankToDefault(URLConnection.guessContentTypeFromName(fileName), "application/octet-stream");
        String presignedUrl = storageService.generatePresignedUploadUrl(filePath, expiration, contentType);
        if (StrUtil.isNotBlank(presignedUrl)) {
            // 确认入库时校验原上传人及签发时使用的平台
            redisUtils.set(PRESIGNED_UPLOAD + filePath,
                    SecurityUtils.getUserId() + ":" + fileUploadProperties.getPlatform().name(),
                    expiration.getSeconds(), TimeUnit.SECONDS);
        }

        Map<String, String> response = new HashMap<>();
        response.put("uploadUrl", presignedUrl);
        response.put("filePath", filePath);
        response.put("contentType", contentType);
        response.put("expiresIn", String.valueOf(expiration.getSeconds())); // 秒
        return response;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public FileMetadata completePresignedUpload(PresignedUploadCompleteDTO dto) {
        String filePath = dto.getFilePath().trim();
        Long userId = SecurityUtils.getUserId();
        String ticket = redisUtils.get(PRESIGNED_UPLOAD + filePath);

        FileMetadata existing = fileMetadataMapper.selectOne(new LambdaQueryWrapper<FileMetadata>()
                .eq(FileMetadata::getFilePath, filePath));
        if (existing != null) {
            if (!userId.equals(existing.getCreateBy())) {
                throw new BusinessException("无权确认此文件");
            }
            populateAccessUrl(existing);
            return existing;
        }

        String prefix = userId + ":";
        if (ticket == null || !ticket.startsWith(prefix)) {
            throw new BusinessException("上传凭证已过期或无权确认此文件");
        }
        String platform = ticket.substring(prefix.length());
        String lock = PRESIGNED_UPLOAD + "lock:" + filePath;
        String owner = UUID.randomUUID().toString();
        if (!redisUtils.tryLock(lock, owner, 1, TimeUnit.MINUTES)) {
            throw new BusinessException("文件正在确认，请稍后重试");
        }
        deferUploadLockRelease(lock, owner);

        // 持锁后重新读取，避免重复确认创建多份文件记录
        existing = fileMetadataMapper.selectOne(new LambdaQueryWrapper<FileMetadata>()
                .eq(FileMetadata::getFilePath, filePath).last("FOR UPDATE"));
        if (existing != null) {
            if (!userId.equals(existing.getCreateBy())) {
                throw new BusinessException("无权确认此文件");
            }
            populateAccessUrl(existing);
            return existing;
        }

        FileStorageService.StoredObject object = resolveStorageService(platform).stat(filePath);
        if (!Objects.equals(dto.getFileSize(), object.getSize())) {
            throw new BusinessException("上传文件大小与实际对象不一致");
        }

        FileMetadata metadata = new FileMetadata()
                .setCreateBy(userId)
                .setFileName(FileUtil.getName(filePath))
                .setOriginalFileName(dto.getOriginalFileName().trim())
                .setSuffix(FileUtil.extName(filePath))
                .setFilePath(filePath)
                .setFileSize(object.getSize())
                .setContentType(StrUtil.blankToDefault(object.getContentType(), "application/octet-stream"))
                .setPlatform(platform)
                .setUploadTime(new Date());

        fileMetadataMapper.insert(metadata);
        populateAccessUrl(metadata);
        return metadata;
    }

    /**
     * 提交或回滚后释放确认锁，重试可以读取已提交的文件记录
     */
    private void deferUploadLockRelease(String lock, String owner) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                redisUtils.unlock(lock, owner);
            }
        });
    }

    @Override
    public Map<String, String> getTemporaryDownloadUrl(String filePath, long expirationSeconds) {
        if (expirationSeconds > 60) {
            throw new BusinessException("过期时间不能超过60秒");
        }

        FileMetadata fileMetadata = getMetadataByFilePath(filePath);
        FileStorageService storageService = resolveStorageService(fileMetadata.getPlatform());

        if (!storageService.exists(fileMetadata.getFilePath())) {
            throw new BusinessException("文件不存在");
        }

        Duration expiration = Duration.ofSeconds(expirationSeconds);
        String temporaryUrl = storageService.getTemporaryDownloadUrl(fileMetadata.getFilePath(), expiration);
        temporaryUrl = normalizePublicDownloadUrl(temporaryUrl);

        Map<String, String> response = new HashMap<>();
        response.put("downloadUrl", temporaryUrl);
        response.put("expiresIn", String.valueOf(expirationSeconds));

        return response;
    }

    @Override
    public String resolvePublicAccessUrl(String filePath) {
        if (StrUtil.isBlank(filePath)) {
            return filePath;
        }

        String normalized = filePath.trim();
        String lowerUrl = normalized.toLowerCase();
        if (lowerUrl.startsWith("http://") || lowerUrl.startsWith("https://")) {
            return normalized;
        }

        LambdaQueryWrapper<FileMetadata> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(FileMetadata::getFilePath, normalized);
        FileMetadata metadata = fileMetadataMapper.selectOne(queryWrapper);
        if (ObjectUtils.isNull(metadata) || ObjectUtils.isNull(metadata.getId())) {
            return normalized;
        }

        try {
            return buildAccessUrl(metadata);
        } catch (Exception e) {
            log.warn("解析文件公开访问URL失败, filePath={}", normalized, e);
            return normalized;
        }
    }

    private String buildFilePath(String directory, String fileName) {
        if (StrUtil.isNotBlank(directory)) {
            directory = directory.trim();
            if (directory.contains("..") || directory.contains("\\") || !directory.matches("^[a-zA-Z0-9_\\-/]+$")) {
                throw new BusinessException("目录参数包含非法字符");
            }
        }
        String uniqueFileName = IdUtil.simpleUUID() + FileConstants.POINT + FileUtil.extName(fileName);
        return (StrUtil.isNotBlank(directory) ? directory + FileConstants.SEPARATOR : "") + FileConstants.getFileFolder() + FileConstants.SEPARATOR + uniqueFileName;
    }

    private FileMetadata getMetadataByFilePath(String filePath) {
        LambdaQueryWrapper<FileMetadata> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(FileMetadata::getFilePath, filePath);
        FileMetadata fileMetadata = fileMetadataMapper.selectOne(queryWrapper);
        if (ObjectUtils.isNull(fileMetadata)) {
            throw new BusinessException("文件不存在");
        }
        return fileMetadata;
    }

    private FileStorageService resolveStorageService(String platform) {
        StoragePlatform storagePlatform;
        try {
            storagePlatform = StoragePlatform.valueOf(platform);
        } catch (Exception e) {
            throw new BusinessException("文件存储平台不支持");
        }
        return fileStorageServiceFactory.getFileStorageService(storagePlatform);
    }

    private void populateAccessUrl(FileMetadata metadata) {
        if (ObjectUtils.isNull(metadata) || ObjectUtils.isNull(metadata.getId())) {
            return;
        }
        metadata.setAccessUrl(buildAccessUrl(metadata));
    }

    private String buildAccessUrl(FileMetadata metadata) {
        if (!FileConstants.isImageExtension(metadata.getSuffix())) {
            return null;
        }
        String cdnAccessUrl = buildCdnAccessUrl(metadata);
        if (StrUtil.isNotBlank(cdnAccessUrl)) {
            return cdnAccessUrl;
        }

        Long fileId = metadata.getId();
        if (ObjectUtils.isNull(fileId)) {
            throw new BusinessException("文件ID不能为空");
        }

        String publicBaseUrl = fileUploadProperties.getPublicBaseUrl();
        if (StrUtil.isBlank(publicBaseUrl)) {
            throw new BusinessException("请先配置 file.upload.public-base-url");
        }
        String baseUrl = StrUtil.removeSuffix(publicBaseUrl.trim(), "/");
        return baseUrl + "/file/preview/" + fileId;
    }

    private String buildCdnAccessUrl(FileMetadata metadata) {
        if (ObjectUtils.isNull(metadata) || StrUtil.isBlank(metadata.getFilePath()) || !isMinioPlatform(metadata.getPlatform())) {
            return null;
        }

        // 对象存储会按自身的 Content-Type 响应，类型不一致时走后端图片流
        String imageContentType = FileConstants.getImageContentType(metadata.getSuffix());
        if (imageContentType == null || !imageContentType.equalsIgnoreCase(metadata.getContentType())) {
            return null;
        }

        String cdnBaseUrl = fileUploadProperties.getCdnBaseUrl();
        if (StrUtil.isBlank(cdnBaseUrl)) {
            return null;
        }

        String baseUrl = StrUtil.removeSuffix(cdnBaseUrl.trim(), "/");
        String relativePath = StrUtil.removePrefix(metadata.getFilePath().trim(), "/");
        return baseUrl + FileConstants.SEPARATOR + relativePath;
    }

    private boolean isMinioPlatform(String platform) {
        return StoragePlatform.MINIO.name().equals(platform);
    }

    private String normalizePublicDownloadUrl(String downloadUrl) {
        if (StrUtil.isBlank(downloadUrl)) {
            return downloadUrl;
        }
        String lowerUrl = downloadUrl.trim().toLowerCase();
        if (lowerUrl.startsWith("http://") || lowerUrl.startsWith("https://")) {
            return downloadUrl;
        }

        String publicBaseUrl = fileUploadProperties.getPublicBaseUrl();
        if (StrUtil.isBlank(publicBaseUrl)) {
            throw new BusinessException("请先配置 file.upload.public-base-url");
        }
        String baseUrl = StrUtil.removeSuffix(publicBaseUrl.trim(), "/");
        String normalizedPath = downloadUrl.startsWith(FileConstants.SEPARATOR)
                ? downloadUrl
                : FileConstants.SEPARATOR + downloadUrl;
        return baseUrl + normalizedPath;
    }
}
