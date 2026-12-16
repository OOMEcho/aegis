package com.aegis.modules.permission.service.impl;

import com.aegis.common.constant.CommonConstants;
import com.aegis.common.domain.vo.PageVO;
import com.aegis.common.exception.BusinessException;
import com.aegis.modules.permission.domain.dto.PermissionDTO;
import com.aegis.modules.permission.domain.entity.Permission;
import com.aegis.modules.permission.domain.vo.PermissionVO;
import com.aegis.modules.permission.mapper.PermissionMapper;
import com.aegis.modules.permission.service.PermissionConvert;
import com.aegis.modules.permission.service.PermissionService;
import com.aegis.utils.PageUtils;
import com.aegis.utils.SecurityUtils;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.ObjectUtils;
import com.baomidou.mybatisplus.core.toolkit.StringUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 权限业务实现层
 *
 * @author xuesong.lei
 * @since 2026-01-12
 */
@Service
@RequiredArgsConstructor
public class PermissionServiceImpl implements PermissionService {

    private final PermissionMapper permissionMapper;

    private final PermissionConvert permissionConvert;

    @Override
    public PageVO<PermissionVO> pageList(PermissionDTO dto) {
        LambdaQueryWrapper<Permission> queryWrapper = buildQueryWrapper(dto);
        return PageUtils.of(dto).pagingAndConvert(permissionMapper, queryWrapper, permissionConvert::toPermissionVo);
    }

    @Override
    public List<PermissionVO> list(PermissionDTO dto) {
        LambdaQueryWrapper<Permission> queryWrapper = buildQueryWrapper(dto);
        return permissionMapper.selectList(queryWrapper).stream()
                .map(permissionConvert::toPermissionVo)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String effective(Long id) {
        Permission permission = permissionMapper.selectById(id);
        if (permission == null) {
            throw new BusinessException("权限不存在");
        }

        permission.setStatus(CommonConstants.NORMAL_STATUS.equals(permission.getStatus()) ?
                CommonConstants.DISABLE_STATUS : CommonConstants.NORMAL_STATUS);
        permission.setUpdateBy(SecurityUtils.getUserId());

        if (permissionMapper.updateById(permission) != 1) {
            throw new BusinessException("数据已更新或删除，请刷新后重试");
        }

        return CommonConstants.SUCCESS_MESSAGE;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String add(PermissionDTO dto) {
        Permission permission = permissionConvert.toPermission(dto);

        // 检查权限编码是否已存在
        checkPermCodeExists(permission.getPermCode(), null);

        permission.setCreateBy(SecurityUtils.getUserId());
        permissionMapper.insert(permission);

        return CommonConstants.SUCCESS_MESSAGE;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String update(PermissionDTO dto) {
        Permission permission = permissionConvert.toPermission(dto);

        // 资源、菜单和角色按权限编码关联，编辑时保留原编码
        Permission existing = permissionMapper.selectById(permission.getId());
        if (existing == null) {
            throw new BusinessException("权限不存在");
        }
        if (!existing.getPermCode().equals(permission.getPermCode())) {
            throw new BusinessException("权限编码创建后不能修改");
        }

        permission.setUpdateBy(SecurityUtils.getUserId());
        if (permissionMapper.updateById(permission) != 1) {
            throw new BusinessException("数据已更新或删除，请刷新后重试");
        }

        return CommonConstants.SUCCESS_MESSAGE;
    }

    private void checkPermCodeExists(String permCode, Long excludeId) {
        LambdaQueryWrapper<Permission> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(Permission::getPermCode, permCode)
                .ne(ObjectUtils.isNotNull(excludeId), Permission::getId, excludeId);

        if (permissionMapper.selectCount(queryWrapper) > 0) {
            throw new BusinessException("权限编码已存在");
        }
    }

    private LambdaQueryWrapper<Permission> buildQueryWrapper(PermissionDTO dto) {
        LambdaQueryWrapper<Permission> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.like(StringUtils.isNotBlank(dto.getPermCode()), Permission::getPermCode, dto.getPermCode())
                .like(StringUtils.isNotBlank(dto.getPermName()), Permission::getPermName, dto.getPermName())
                .eq(StringUtils.isNotBlank(dto.getPermType()), Permission::getPermType, dto.getPermType())
                .eq(StringUtils.isNotBlank(dto.getStatus()), Permission::getStatus, dto.getStatus());
        return queryWrapper;
    }
}
