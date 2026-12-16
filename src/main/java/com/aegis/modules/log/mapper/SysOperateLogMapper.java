package com.aegis.modules.log.mapper;

import com.aegis.modules.log.domain.entity.SysOperateLog;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 针对表【t_sys_operate_log(操作日志表)】的数据库操作Mapper
 *
 * @author xuesong.lei
 * @since 2025-08-21
 * @see SysOperateLog
 */
public interface SysOperateLogMapper extends BaseMapper<SysOperateLog> {

    /**
     * 按时间和主键倒序查询一批待导出的操作日志
     *
     * @param query 包含筛选条件和游标的查询条件
     * @param limit 每批最大记录数
     * @return 操作日志列表
     */
    List<SysOperateLog> selectExportBatch(@Param("ew") LambdaQueryWrapper<SysOperateLog> query,
                                          @Param("limit") int limit);

    /**
     * 批量删除截止时间之前的操作日志
     *
     * @param cutoff 截止时间
     * @return 本批删除的记录数，最多1000条
     */
    int deleteExpired(LocalDateTime cutoff);
}
