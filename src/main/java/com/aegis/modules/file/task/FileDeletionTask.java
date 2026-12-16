package com.aegis.modules.file.task;

import com.aegis.common.file.FileStorageServiceFactory;
import com.aegis.common.file.StoragePlatform;
import com.aegis.modules.file.domain.entity.FileMetadata;
import com.aegis.modules.file.mapper.FileMetadataMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class FileDeletionTask {
    private final FileMetadataMapper mapper;
    private final FileStorageServiceFactory factory;

    @Scheduled(fixedDelay = 30000)
    public void removePendingFiles() {
        for (FileMetadata file : mapper.pendingDeletes()) {
            try {
                if (mapper.claimDelete(file.getId()) == 1) {
                    factory.getFileStorageService(StoragePlatform.valueOf(file.getPlatform()))
                            .delete(file.getFilePath());
                    mapper.finishDelete(file.getId());
                }
            } catch (RuntimeException ex) {
                log.warn("物理删除失败，稍后重试，文件ID={}", file.getId(), ex);
            }
        }
    }
}
