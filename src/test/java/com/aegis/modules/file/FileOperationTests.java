package com.aegis.modules.file;

import com.aegis.common.exception.BusinessException;
import com.aegis.common.file.FileStorageServiceFactory;
import com.aegis.common.file.StoragePlatform;
import com.aegis.common.file.config.FileUploadProperties;
import com.aegis.common.file.service.FileStorageService;
import com.aegis.common.file.service.impl.LocalFileStorageServiceImpl;
import com.aegis.modules.file.domain.entity.FileMetadata;
import com.aegis.modules.file.domain.vo.BatchUploadResult;
import com.aegis.modules.file.mapper.FileMetadataMapper;
import com.aegis.modules.file.service.FileService;
import com.aegis.modules.file.service.impl.FileServiceImpl;
import com.aegis.modules.file.task.FileDeletionTask;
import com.aegis.utils.SecurityUtils;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.nio.file.Path;
import java.sql.Connection;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

/**
 * 文件上传事务及删除重试测试
 *
 * @author xuesong.lei
 * @since 2026-12-16
 */
class FileOperationTests {

    private final FileStorageServiceFactory factory = mock(FileStorageServiceFactory.class);
    private final FileStorageService storage = mock(FileStorageService.class);
    private final FileMetadataMapper mapper = mock(FileMetadataMapper.class);

    @Test
    void platformUploadRemovesLocalFileWhenMetadataInsertFails(@TempDir Path directory) {
        FileUploadProperties properties = new FileUploadProperties();
        properties.getLocal().setPath(directory.toString());
        when(factory.getFileStorageService(StoragePlatform.LOCAL))
                .thenReturn(new LocalFileStorageServiceImpl(properties, mapper));
        JdbcDataSource source = new JdbcDataSource();
        source.setURL("jdbc:h2:mem:platform_upload");
        DataSourceTransactionManager manager = new DataSourceTransactionManager(source);
        ProxyFactory proxy = new ProxyFactory(new FileServiceImpl(factory, null, manager, mapper, properties));
        TransactionInterceptor interceptor = new TransactionInterceptor();
        interceptor.setTransactionManager(manager);
        interceptor.setTransactionAttributeSource(new AnnotationTransactionAttributeSource());
        proxy.addAdvice(interceptor);
        FileService uploads = (FileService) proxy.getProxy();
        when(mapper.insert(any(FileMetadata.class))).thenAnswer(call -> {
            assertThat(new File(call.<FileMetadata>getArgument(0).getFilePath())).isFile();
            throw new BusinessException("模拟元数据写入失败");
        });
        try (MockedStatic<SecurityUtils> security = mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getUserId).thenReturn(1L);
            assertThatThrownBy(() -> uploads.uploadFileWithPlatform(StoragePlatform.LOCAL, file("demo.txt"), null))
                    .isInstanceOf(BusinessException.class);
        }
        ArgumentCaptor<FileMetadata> inserted = ArgumentCaptor.forClass(FileMetadata.class);
        verify(mapper).insert(inserted.capture());
        assertThat(new File(inserted.getValue().getFilePath())).doesNotExist();
    }

    @Test
    void failedItemDoesNotRollbackNeighbors() throws Exception {
        JdbcDataSource source = new JdbcDataSource();
        source.setURL("jdbc:h2:mem:file_batch;MODE=MySQL");
        try (Connection connection = source.getConnection()) {
            connection.createStatement().execute("CREATE TABLE uploaded (filename VARCHAR(20))");
            JdbcTemplate jdbc = new JdbcTemplate(source);
            when(factory.getFileStorageService()).thenReturn(storage);
            when(storage.upload(any(), any())).thenAnswer(call -> {
                String name = call.<MultipartFile>getArgument(0).getOriginalFilename();
                jdbc.update("INSERT INTO uploaded VALUES (?)", name);
                if ("bad".equals(name)) throw new BusinessException("上传失败");
                return new FileMetadata().setFileName(name);
            });
            FileServiceImpl service = new FileServiceImpl(factory, null,
                    new DataSourceTransactionManager(source), mapper, null);
            MultipartFile[] files = {file("first"), file("bad"), file("last")};
            List<BatchUploadResult> results = service.uploadBatchFiles(files, null);
            assertThat(results).extracting(BatchUploadResult::getError).containsExactly(null, "上传失败", null);
            assertThat(jdbc.queryForList("SELECT filename FROM uploaded", String.class))
                    .containsExactlyInAnyOrder("first", "last");
        }
    }

    private MultipartFile file(String name) {
        return new MockMultipartFile("files", name, "text/plain", new byte[]{1});
    }

    @Test
    void failedDeletionRemainsPendingUntilStorageSucceeds() {
        FileMetadata file = new FileMetadata().setId(42L).setPlatform("LOCAL").setFilePath("example");
        when(mapper.pendingDeletes()).thenReturn(Collections.singletonList(file));
        when(mapper.claimDelete(42L)).thenReturn(1, 0, 1);
        when(factory.getFileStorageService(StoragePlatform.LOCAL)).thenReturn(storage);
        doThrow(new BusinessException("retry")).doNothing().when(storage).delete("example");
        FileDeletionTask task = new FileDeletionTask(mapper, factory);
        task.removePendingFiles();
        task.removePendingFiles();
        verify(mapper, never()).finishDelete(42L);
        task.removePendingFiles();
        verify(storage, times(2)).delete("example");
        verify(mapper).finishDelete(42L);
    }
}
