package com.aegis.modules.file.mapper;

import com.aegis.modules.file.domain.entity.FileMetadata;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;

import java.util.List;

/**
 * 针对表【t_file_metadata(文件元数据表)】的数据库操作Mapper
 *
 * @author xuesong.lei
 * @since 2025-09-09
 * @see FileMetadata
 */
public interface FileMetadataMapper extends BaseMapper<FileMetadata> {

    /**
     * 逻辑删除文件并标记为待清理
     *
     * @param id 文件ID
     * @return 受影响的行数，0表示文件不存在或已删除
     */
    int enqueueDelete(Long id);

    /**
     * 按下次执行时间和文件ID查询本批待清理文件
     *
     * @return 待清理的文件列表，最多50条
     */
    List<FileMetadata> pendingDeletes();

    /**
     * 领取文件删除任务，将下次执行时间推迟5分钟，防止多个实例重复处理
     *
     * @param id 文件ID
     * @return 受影响的行数，1表示领取成功
     */
    int claimDelete(Long id);

    /**
     * 实际文件删除成功后清除下次执行时间，保留文件元数据
     *
     * @param id 文件ID
     * @return 受影响的行数
     */
    int finishDelete(Long id);
}
