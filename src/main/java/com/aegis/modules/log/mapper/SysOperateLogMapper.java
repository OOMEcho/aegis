package com.aegis.modules.log.mapper;

import com.aegis.modules.log.domain.entity.SysOperateLog;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 针对表【t_sys_operate_log(操作日志表)】的数据库操作Mapper
 *
 * @author xuesong.lei
 * @since 2025-08-21
 * @Entity: com.aegis.modules.log.domain.entity.SysOperateLog
 */
public interface SysOperateLogMapper extends BaseMapper<SysOperateLog> {

    List<SysOperateLog> selectExportBatch(@Param("ew") LambdaQueryWrapper<SysOperateLog> query,
                                          @Param("limit") int limit);

    int deleteExpired(java.time.LocalDateTime cutoff);

}
