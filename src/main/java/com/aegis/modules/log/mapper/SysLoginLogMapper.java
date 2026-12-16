package com.aegis.modules.log.mapper;

import com.aegis.modules.common.domain.vo.AccessTrendVO;
import com.aegis.modules.log.domain.entity.SysLoginLog;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 针对表【t_sys_login_log(登录日志表)】的数据库操作Mapper
 *
 * @author xuesong.lei
 * @since 2025-08-30
 * @Entity: com.aegis.modules.log.domain.entity.SysLoginLog
 */
public interface SysLoginLogMapper extends BaseMapper<SysLoginLog> {

    List<SysLoginLog> selectExportBatch(@Param("ew") LambdaQueryWrapper<SysLoginLog> query,
                                          @Param("limit") int limit);

    int deleteExpired(java.time.LocalDateTime cutoff);

    /**
     * 按天统计访问量
     *
     * @param days 天数
     * @return 访问趋势列表
     */
    List<AccessTrendVO> selectAccessTrend(@Param("days") Integer days);
}
