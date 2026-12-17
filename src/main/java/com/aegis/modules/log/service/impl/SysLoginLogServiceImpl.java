package com.aegis.modules.log.service.impl;

import com.aegis.common.domain.vo.PageVO;
import com.aegis.modules.log.domain.dto.SysLoginLogDTO;
import com.aegis.modules.log.domain.entity.SysLoginLog;
import com.aegis.modules.log.mapper.SysLoginLogMapper;
import com.aegis.modules.log.service.SysLoginLogService;
import com.aegis.utils.PageUtils;
import com.aegis.utils.ResponseUtils;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.StringUtils;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;

/**
 * 登录业务实现层
 *
 * @author xuesong.lei
 * @since 2025-09-07
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SysLoginLogServiceImpl implements SysLoginLogService {

    private final SysLoginLogMapper sysLoginLogMapper;

    @Override
    public PageVO<SysLoginLog> pageList(SysLoginLogDTO dto) {
        LambdaQueryWrapper<SysLoginLog> queryWrapper = getQueryWrapper(dto);
        return PageUtils.of(dto).paging(sysLoginLogMapper, queryWrapper);
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public void export(SysLoginLogDTO dto, HttpServletResponse response) {
        ResponseUtils.setExcelResponse(response);
        try {
            LogExporter.write(response.getOutputStream(), "登录日志", SysLoginLog.class,
                    (cursor, limit) -> {
                        LambdaQueryWrapper<SysLoginLog> query = getQueryWrapper(dto);
                        if (cursor != null) {
                            query.and(w -> w.lt(SysLoginLog::getLoginTime, cursor.getLoginTime())
                                    .or().eq(SysLoginLog::getLoginTime, cursor.getLoginTime())
                                    .lt(SysLoginLog::getId, cursor.getId()));
                        }
                        return sysLoginLogMapper.selectExportBatch(query, limit);
                    });
        } catch (IOException e) {
            log.error("登录日志导出失败", e);
            throw new RuntimeException("登录日志导出失败", e);
        }
    }

    private LambdaQueryWrapper<SysLoginLog> getQueryWrapper(SysLoginLogDTO dto) {
        LambdaQueryWrapper<SysLoginLog> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.like(StringUtils.isNotBlank(dto.getLoginLocal()), SysLoginLog::getLoginLocal, dto.getLoginLocal())
                .like(StringUtils.isNotBlank(dto.getLoginUsername()), SysLoginLog::getLoginUsername, dto.getLoginUsername())
                .eq(StringUtils.isNotBlank(dto.getLoginStatus()), SysLoginLog::getLoginStatus, dto.getLoginStatus())
                .ge(dto.getBeginTime() != null, SysLoginLog::getLoginTime, dto.getBeginTime())
                .lt(dto.getEndTime() != null, SysLoginLog::getLoginTime,
                        dto.getEndTime() == null ? null : dto.getEndTime().plusDays(1))
                .orderByDesc(SysLoginLog::getLoginTime, SysLoginLog::getId);
        return queryWrapper;
    }
}
