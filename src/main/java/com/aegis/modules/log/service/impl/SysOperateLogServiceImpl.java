package com.aegis.modules.log.service.impl;

import com.aegis.common.domain.vo.PageVO;
import com.aegis.modules.log.domain.dto.SysOperateLogDTO;
import com.aegis.modules.log.domain.entity.SysOperateLog;
import com.aegis.modules.log.mapper.SysOperateLogMapper;
import com.aegis.modules.log.service.SysOperateLogService;
import com.aegis.utils.PageUtils;
import com.aegis.utils.ResponseUtils;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.StringUtils;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.ObjectUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;

/**
 * 系统操作日志业务实现层
 *
 * @author xuesong.lei
 * @since 2025-08-23
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SysOperateLogServiceImpl implements SysOperateLogService {

    private final SysOperateLogMapper sysOperateLogMapper;

    @Override
    public PageVO<SysOperateLog> pageList(SysOperateLogDTO dto) {
        LambdaQueryWrapper<SysOperateLog> queryWrapper = getQueryWrapper(dto);
        return PageUtils.of(dto).paging(sysOperateLogMapper, queryWrapper);
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public void export(SysOperateLogDTO dto, HttpServletResponse response) {
        ResponseUtils.setExcelResponse(response);
        try {
            LogExporter.write(response.getOutputStream(), "操作日志", SysOperateLog.class,
                    (cursor, limit) -> {
                        LambdaQueryWrapper<SysOperateLog> query = getQueryWrapper(dto);
                        if (cursor != null) {
                            query.and(w -> w.lt(SysOperateLog::getOperateTime, cursor.getOperateTime())
                                    .or().eq(SysOperateLog::getOperateTime, cursor.getOperateTime())
                                    .lt(SysOperateLog::getId, cursor.getId()));
                        }
                        return sysOperateLogMapper.selectExportBatch(query, limit);
                    });
        } catch (IOException e) {
            log.error("操作日志导出失败", e);
            throw new RuntimeException("操作日志导出失败", e);
        }
    }

    private LambdaQueryWrapper<SysOperateLog> getQueryWrapper(SysOperateLogDTO dto) {
        LambdaQueryWrapper<SysOperateLog> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.like(StringUtils.isNotBlank(dto.getModuleTitle()), SysOperateLog::getModuleTitle, dto.getModuleTitle())
                .like(StringUtils.isNotBlank(dto.getOperateUser()), SysOperateLog::getOperateUser, dto.getOperateUser())
                .eq(ObjectUtils.isNotEmpty(dto.getBusinessType()), SysOperateLog::getBusinessType, dto.getBusinessType())
                .eq(StringUtils.isNotBlank(dto.getOperateStatus()), SysOperateLog::getOperateStatus, dto.getOperateStatus())
                .ge(dto.getBeginTime() != null, SysOperateLog::getOperateTime, dto.getBeginTime())
                .lt(dto.getEndTime() != null, SysOperateLog::getOperateTime,
                        dto.getEndTime() == null ? null : dto.getEndTime().plusDays(1))
                .orderByDesc(SysOperateLog::getOperateTime, SysOperateLog::getId);
        return queryWrapper;
    }
}
