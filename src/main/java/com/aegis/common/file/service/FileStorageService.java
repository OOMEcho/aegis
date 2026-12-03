package com.aegis.common.file.service;

import com.aegis.modules.file.domain.entity.FileMetadata;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.time.Duration;

/**
 * 文件存储服务接口
 *
 * @author xuesong.lei
 * @since 2025-08-27
 */
public interface FileStorageService {

    /**
     * 上传文件
     */
    FileMetadata upload(MultipartFile file, String directory);

    /**
     * 下载文件
     */
    InputStream download(String filePath);

    /**
     * 删除文件
     */
    void delete(String filePath);

    /**
     * 检查文件是否存在
     */
    boolean exists(String filePath);

    /**
     * 查询存储对象的实际大小和 Content-Type，供预签名上传确认使用
     */
    default StoredObject stat(String filePath) {
        throw new UnsupportedOperationException("当前存储不支持预签名上传确认");
    }

    final class StoredObject {

        private final long size;

        private final String contentType;

        public StoredObject(long size, String contentType) {
            this.size = size;
            this.contentType = contentType;
        }

        public long getSize() {
            return size;
        }

        public String getContentType() {
            return contentType;
        }
    }

    /**
     * 生成预签名URL（用于直接上传到云存储）
     */
    String generatePresignedUploadUrl(String filePath, Duration expiration, String contentType);

    /**
     * 获取文件的临时下载链接
     */
    String getTemporaryDownloadUrl(String filePath, Duration expiration);

}
