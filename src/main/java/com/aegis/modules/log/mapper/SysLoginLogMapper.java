package com.aegis.modules.log.mapper;

import com.aegis.modules.common.domain.vo.AccessTrendVO;
import com.aegis.modules.log.domain.entity.SysLoginLog;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 针对表【t_sys_login_log(登录日志表)】的数据库操作Mapper
 *
 * @author xuesong.lei
 * @since 2025-08-30
 * @see SysLoginLog
 */
public interface SysLoginLogMapper extends BaseMapper<SysLoginLog> {

    /**
     * 按时间和主键倒序查询一批待导出的登录日志
     *
     * @param query 包含筛选条件和游标的查询条件
     * @param limit 每批最大记录数
     * @return 登录日志列表
     */
    List<SysLoginLog> selectExportBatch(@Param("ew") LambdaQueryWrapper<SysLoginLog> query,
                                        @Param("limit") int limit);

    /**
     * 批量删除截止时间之前的登录日志
     *
     * @param cutoff 截止时间
     * @return 本批删除的记录数，最多1000条
     */
    int deleteExpired(LocalDateTime cutoff);

    /**
     * 按天统计访问量
     *
     * @param days 天数
     * @return 访问趋势列表
     */
    List<AccessTrendVO> selectAccessTrend(@Param("days") Integer days);
}
