package com.aegis.modules.file.task;

import com.aegis.common.file.FileStorageServiceFactory;
import com.aegis.common.file.StoragePlatform;
import com.aegis.modules.file.domain.entity.FileMetadata;
import com.aegis.modules.file.mapper.FileMetadataMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 文件删除定时任务器
 *
 * @author xuesong.lei
 * @since 2026-12-16
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FileDeletionTask {

    private final FileMetadataMapper mapper;

    private final FileStorageServiceFactory factory;

    /**
     * 每次执行结束30秒后再次扫描待删除文件，每批最多处理50条
     * 删除失败或执行中断时，已领取的任务在5分钟后可重新领取
     */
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
