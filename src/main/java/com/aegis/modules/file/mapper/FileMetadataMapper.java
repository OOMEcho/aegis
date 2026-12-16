package com.aegis.modules.file.mapper;

import com.aegis.modules.file.domain.entity.FileMetadata;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import java.util.List;

/**
 * 针对表【t_file_metadata(文件元数据表)】的数据库操作Mapper
 *
 * @author xuesong.lei
 * @since 2025-09-09
 * @Entity: com.aegis.modules.file.domain.entity.FileMetadata
 */
public interface FileMetadataMapper extends BaseMapper<FileMetadata> {

    int enqueueDelete(Long id);

    List<FileMetadata> pendingDeletes();

    int claimDelete(Long id);

    int finishDelete(Long id);

}




