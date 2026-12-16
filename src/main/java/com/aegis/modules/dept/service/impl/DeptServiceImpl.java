package com.aegis.modules.dept.service.impl;

import cn.hutool.core.util.StrUtil;
import com.aegis.common.constant.CommonConstants;
import com.aegis.common.domain.vo.TreeVO;
import com.aegis.common.exception.BusinessException;
import com.aegis.modules.dept.domain.dto.DeptDTO;
import com.aegis.modules.dept.domain.entity.Dept;
import com.aegis.modules.dept.domain.vo.DeptVO;
import com.aegis.modules.dept.mapper.DeptMapper;
import com.aegis.modules.dept.service.DeptConvert;
import com.aegis.modules.dept.service.DeptService;
import com.aegis.modules.role.domain.entity.RoleDept;
import com.aegis.modules.role.mapper.RoleDeptMapper;
import com.aegis.modules.user.domain.entity.User;
import com.aegis.modules.user.mapper.UserMapper;
import com.aegis.utils.SecurityUtils;
import com.aegis.utils.TreeUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.ObjectUtils;
import com.baomidou.mybatisplus.core.toolkit.StringUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 部门业务实现层
 *
 * @author xuesong.lei
 * @since 2025-09-09
 */
@Service
@RequiredArgsConstructor
public class DeptServiceImpl implements DeptService {

    private final DeptMapper deptMapper;

    private final UserMapper userMapper;

    private final RoleDeptMapper roleDeptMapper;

    private final DeptConvert deptConvert;

    @Override
    public List<DeptVO> list(DeptDTO dto) {
        return selectDeptList(dto).stream().map(deptConvert::toDeptVo).collect(Collectors.toList());
    }

    @Override
    public DeptVO detail(Long id) {
        return deptConvert.toDeptVo(deptMapper.selectById(id));
    }

    @Override
    public List<DeptVO> exclude(Long id) {
        List<Dept> deptList = deptMapper.selectList(new QueryWrapper<>());
        deptList.removeIf(item -> {
            if (item.getId() != null && item.getId().equals(id)) {
                return true;
            }
            String ancestors = item.getAncestors();
            return ancestors != null && Arrays.asList(ancestors.split(",")).contains(String.valueOf(id));
        });
        return deptList.stream().map(deptConvert::toDeptVo).collect(Collectors.toList());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String delete(Long id) {
        LambdaQueryWrapper<Dept> childDept = new LambdaQueryWrapper<Dept>()
                .eq(Dept::getParentId, id);
        if (deptMapper.selectCount(childDept) > 0) {
            throw new BusinessException("存在下级部门,不允许删除");
        }

        LambdaQueryWrapper<User> userDept = new LambdaQueryWrapper<User>()
                .eq(User::getDeptId, id);
        if (userMapper.selectCount(userDept) > 0) {
            throw new BusinessException("部门存在用户,不允许删除");
        }

        if (deptMapper.deleteById(id) != 1) {
            throw new BusinessException("部门不存在或已删除");
        }
        roleDeptMapper.delete(new LambdaQueryWrapper<RoleDept>().eq(RoleDept::getDeptId, id));

        return CommonConstants.SUCCESS_MESSAGE;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String add(DeptDTO dto) {
        Dept dept = deptConvert.toDept(dto);

        // 只能同一层级下存在相同名称的部门
        checkSameDept(dept);

        Dept parentDept = deptMapper.selectById(dept.getParentId());
        if (parentDept == null) {
            throw new BusinessException("上级部门不存在");
        }
        if (CommonConstants.DISABLE_STATUS.equals(parentDept.getStatus())) {
            throw new BusinessException("部门停用，不允许新增");
        }

        dept.setCreateBy(SecurityUtils.getUserId());
        dept.setAncestors(parentDept.getAncestors() + CommonConstants.COMMA + dept.getParentId());
        deptMapper.insert(dept);

        return CommonConstants.SUCCESS_MESSAGE;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String update(DeptDTO dto) {
        Dept dept = deptConvert.toDept(dto);

        // 只能同一层级下存在相同名称的部门
        checkSameDept(dept);

        if (dept.getParentId().equals(dept.getId())) {
            throw new BusinessException("修改部门'" + dept.getDeptName() + "'失败,上级部门不能是自己");
        }

        // 如果要停用部门，检查是否有启用的子部门
        if (CommonConstants.DISABLE_STATUS.equals(dept.getStatus())) {
            if (hasNormalChildDept(dept.getId())) {
                throw new BusinessException("该部门包含未停用的子部门");
            }
        }

        Dept oldDept = deptMapper.selectById(dept.getId());
        if (oldDept == null) {
            throw new BusinessException("部门不存在");
        }
        if (!dept.getParentId().equals(oldDept.getParentId())) {
            Dept newParent = deptMapper.selectById(dept.getParentId());
            if (newParent == null) {
                throw new BusinessException("上级部门不存在");
            }
            if (Arrays.asList(newParent.getAncestors().split(",")).contains(String.valueOf(dept.getId()))) {
                throw new BusinessException("上级部门不能选择自己的下级");
            }
            String newAncestors = newParent.getAncestors() + CommonConstants.COMMA + newParent.getId();
            dept.setAncestors(newAncestors);
            // 更新下属部门的所有祖先路径
            updateDeptChildren(dept.getId(), newAncestors, oldDept.getAncestors());
        } else {
            dept.setAncestors(oldDept.getAncestors());
        }

        dept.setUpdateBy(SecurityUtils.getUserId());

        if (deptMapper.updateById(dept) != 1) {
            throw new BusinessException("数据已更新或删除，请刷新后重试");
        }

        if (CommonConstants.NORMAL_STATUS.equals(dept.getStatus()) && StrUtil.isNotEmpty(dept.getAncestors()) && !CommonConstants.DEPT_ANCESTOR_ID.equals(dept.getAncestors())) {
            // 如果该部门是启动状态，则启动该部门的所有上级部门
            updateParentDeptStatusNormal(dept);
        }

        return CommonConstants.SUCCESS_MESSAGE;
    }

    @Override
    public List<TreeVO> tree(DeptDTO dto) {
        List<Dept> deptList = selectDeptList(dto);

        List<Dept> deptTree = TreeUtil.makeTree(
                deptList,
                Dept::getParentId,
                Dept::getId,
                dept -> dept.getParentId() == null || dept.getParentId() == 0L,
                Dept::setChildren);

        return deptTree.stream().map(TreeVO::new).collect(Collectors.toList());
    }

    private List<Dept> selectDeptList(DeptDTO dto) {
        LambdaQueryWrapper<Dept> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.like(StringUtils.isNotBlank(dto.getDeptName()), Dept::getDeptName, dto.getDeptName())
                .eq(StringUtils.isNotBlank(dto.getStatus()), Dept::getStatus, dto.getStatus())
                .orderBy(true, true, Dept::getParentId, Dept::getOrderNum);
        return deptMapper.selectList(queryWrapper);
    }

    private void checkSameDept(Dept dept) {
        LambdaQueryWrapper<Dept> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(Dept::getDeptName, dept.getDeptName())
                .eq(Dept::getParentId, dept.getParentId())
                .ne(ObjectUtils.isNotEmpty(dept.getId()), Dept::getId, dept.getId());
        if (deptMapper.selectCount(queryWrapper) > 0) {
            throw new BusinessException("同一层级下存在相同名称的部门");
        }
    }

    /**
     * 递归检查是否有启用状态的子部门
     *
     * @param deptId 部门ID
     * @return true-存在启用的子部门，false-不存在
     */
    private boolean hasNormalChildDept(Long deptId) {
        // 查询所有直接子部门
        LambdaQueryWrapper<Dept> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(Dept::getParentId, deptId);
        List<Dept> children = deptMapper.selectList(queryWrapper);

        if (children == null || children.isEmpty()) {
            return false;
        }

        // 检查直接子部门是否有启用状态的
        for (Dept child : children) {
            if (CommonConstants.NORMAL_STATUS.equals(child.getStatus())) {
                return true;
            }
            // 递归检查孙部门
            if (hasNormalChildDept(child.getId())) {
                return true;
            }
        }

        return false;
    }

    /**
     * 递归更新子部门的祖先节点信息
     *
     * @param id 父部门ID
     * @param newAncestors 新的祖先节点信息
     * @param oldAncestors 旧的祖先节点信息
     */
    private void updateDeptChildren(Long id, String newAncestors, String oldAncestors) {
        // 查询所有直接子部门
        LambdaQueryWrapper<Dept> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(Dept::getParentId, id);
        List<Dept> children = deptMapper.selectList(queryWrapper);

        if (children == null || children.isEmpty()) {
            return;
        }

        // 收集所有需要更新的子部门
        List<Dept> updateList = new ArrayList<>();

        // 更新每个子部门的祖先节点
        for (Dept child : children) {
            String oldChildAncestors = child.getAncestors();

            // 将子部门的祖先节点中的旧父节点信息替换为新父节点信息
            // 例如：oldAncestors="0,1", newAncestors="0,2"
            //      oldChildAncestors="0,1,3" -> newChildAncestors="0,2,3"
            String newChildAncestors = oldChildAncestors.replaceFirst("^" + oldAncestors, newAncestors);

            child.setAncestors(newChildAncestors);
            updateList.add(child);

            // 递归更新孙部门
            updateDeptChildren(child.getId(), newChildAncestors, oldChildAncestors);
        }

        // 批量更新
        deptMapper.updateBatchAncestors(updateList);
    }

    private void updateParentDeptStatusNormal(Dept dept) {
        String ancestors = dept.getAncestors();
        if (ancestors == null || ancestors.isEmpty()) {
            return;
        }
        List<Long> deptIds = Arrays.stream(ancestors.split(","))
                .filter(s -> !s.isEmpty())
                .map(Long::valueOf)
                .collect(Collectors.toList());
        if (deptIds.isEmpty()) {
            return;
        }
        LambdaUpdateWrapper<Dept> updateWrapper = new LambdaUpdateWrapper<>();
        updateWrapper.set(Dept::getStatus, CommonConstants.NORMAL_STATUS)
                .setSql("version = version + 1")
                .ne(Dept::getStatus, CommonConstants.NORMAL_STATUS)
                .in(Dept::getId, deptIds);
        deptMapper.update(updateWrapper);
    }
}
