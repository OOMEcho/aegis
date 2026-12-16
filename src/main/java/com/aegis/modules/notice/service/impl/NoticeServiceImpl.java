package com.aegis.modules.notice.service.impl;

import com.aegis.common.constant.CommonConstants;
import com.aegis.common.domain.vo.PageVO;
import com.aegis.common.exception.BusinessException;
import com.aegis.modules.notice.domain.dto.NoticeDTO;
import com.aegis.modules.notice.domain.entity.Notice;
import com.aegis.modules.notice.domain.entity.NoticeUser;
import com.aegis.modules.notice.domain.vo.NoticeAdminVO;
import com.aegis.modules.notice.mapper.NoticeMapper;
import com.aegis.modules.notice.mapper.NoticeUserMapper;
import com.aegis.modules.notice.service.NoticeConvert;
import com.aegis.modules.notice.service.NoticeService;
import com.aegis.utils.HtmlSanitizer;
import com.aegis.utils.PageUtils;
import com.aegis.utils.SecurityUtils;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.StringUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 通知业务实现层
 *
 * @author xuesong.lei
 * @since 2025-09-10
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NoticeServiceImpl implements NoticeService {

    /**
     * 通知发布状态
     */
    private enum NoticeStatus {

        /** 未发布 */
        DRAFT("0"),

        /** 已发布 */
        PUBLISHED("1"),

        /** 已撤销 */
        REVOKED("2");

        private final String code;

        NoticeStatus(String code) {
            this.code = code;
        }
    }

    private static final String PUBLISH_PERMISSION = "system:notice:publish";

    private final NoticeMapper noticeMapper;

    private final NoticeUserMapper noticeUserMapper;

    private final NoticeConvert noticeConvert;

    @Override
    public PageVO<NoticeAdminVO> pageList(NoticeDTO dto) {
        LambdaQueryWrapper<Notice> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.like(StringUtils.isNotBlank(dto.getNoticeTitle()), Notice::getNoticeTitle, dto.getNoticeTitle())
                .eq(StringUtils.isNotBlank(dto.getNoticeType()), Notice::getNoticeType, dto.getNoticeType())
                .eq(StringUtils.isNotBlank(dto.getStatus()), Notice::getStatus, dto.getStatus())
                .orderByDesc(Notice::getCreateTime);

        return PageUtils.of(dto).pagingAndConvert(noticeMapper, queryWrapper, noticeConvert::toNoticeAdminVo);
    }

    @Override
    public NoticeAdminVO detail(Long id) {
        return noticeConvert.toNoticeAdminVo(noticeMapper.selectById(id));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String delete(Long id) {
        Notice notice = getNoticeForUpdate(id);
        if (!NoticeStatus.DRAFT.code.equals(notice.getStatus())) {
            throw new BusinessException("只能删除未发布的通知");
        }

        noticeMapper.deleteById(id);

        return CommonConstants.SUCCESS_MESSAGE;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String add(NoticeDTO dto) {
        // 清理富文本内容，防止XSS攻击
        dto.setNoticeContent(HtmlSanitizer.sanitize(dto.getNoticeContent()));

        Notice notice = noticeConvert.toNotice(dto);
        notice.setCreateBy(SecurityUtils.getUserId());

        boolean shouldPublish = prepareDelivery(dto, notice, null);

        noticeMapper.insert(notice);

        if (shouldPublish) {
            publishNotice(notice);
        }

        return CommonConstants.SUCCESS_MESSAGE;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String update(NoticeDTO dto) {
        // 清理富文本内容，防止XSS攻击
        dto.setNoticeContent(HtmlSanitizer.sanitize(dto.getNoticeContent()));

        Notice existing = getNoticeForUpdate(dto.getId());
        if (dto.getVersion() == null || !Objects.equals(dto.getVersion(), existing.getVersion())) {
            throw new BusinessException("通知已更新，请刷新后重试");
        }
        Notice notice = noticeConvert.toNotice(dto);
        notice.setUpdateBy(SecurityUtils.getUserId());

        // 已发布或已撤回的通知只更新内容等基本信息，保留原收件人和发布时间
        if (!NoticeStatus.DRAFT.code.equals(existing.getStatus())) {
            notice.setStatus(null);
            notice.setTargetType(null);
            notice.setTargetIds(null);
            notice.setPublishTime(null);
            noticeMapper.updateById(notice);
            return CommonConstants.SUCCESS_MESSAGE;
        }

        boolean shouldPublish = prepareDelivery(dto, notice, existing);
        if (notice.getTargetIds() == null) {
            noticeMapper.update(notice, new LambdaUpdateWrapper<Notice>()
                    .eq(Notice::getId, notice.getId()).set(Notice::getTargetIds, null));
        } else {
            noticeMapper.updateById(notice);
        }
        if (shouldPublish) {
            publishNotice(notice);
        }

        return CommonConstants.SUCCESS_MESSAGE;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String publish(Long id) {
        Long currentUserId = SecurityUtils.getUserId();

        doPublish(id, currentUserId);

        return CommonConstants.SUCCESS_MESSAGE;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String revoke(Long id) {
        Notice notice = getNoticeForUpdate(id);
        if (!NoticeStatus.PUBLISHED.code.equals(notice.getStatus())) {
            throw new BusinessException("只能撤销已发布的通知");
        }
        notice.setStatus(NoticeStatus.REVOKED.code); // 撤销状态
        notice.setUpdateBy(SecurityUtils.getUserId());
        noticeMapper.updateById(notice);

        // 删除通知与用户的关联关系
        LambdaQueryWrapper<NoticeUser> queryWrapper = new LambdaQueryWrapper<NoticeUser>()
                .eq(NoticeUser::getNoticeId, id);
        noticeUserMapper.delete(queryWrapper);

        return CommonConstants.SUCCESS_MESSAGE;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void doPublish(Long id, Long userId) {
        Notice notice = getNoticeForUpdate(id);
        if (!NoticeStatus.DRAFT.code.equals(notice.getStatus())) {
            throw new BusinessException("只能发布未发布的通知");
        }

        if (userId == null) {
            // 扫描与加锁之间管理员可能已延期，手动发布不受计划时间限制。
            if (notice.getPublishTime() == null || notice.getPublishTime().after(new Date())) {
                return;
            }
            userId = CommonConstants.SUPER_ADMIN_ID;
        }

        notice.setStatus(NoticeStatus.PUBLISHED.code);
        notice.setUpdateBy(userId);
        notice.setPublishTime(new Date());
        noticeMapper.updateById(notice);

        publishNotice(notice);
    }

    /**
     * 锁定通知，串行处理编辑、发布、撤销和删除
     */
    private Notice getNoticeForUpdate(Long id) {
        Notice notice = noticeMapper.selectOne(new LambdaQueryWrapper<Notice>()
                .eq(Notice::getId, id).last("FOR UPDATE"));
        if (notice == null) {
            throw new BusinessException("通知不存在");
        }
        return notice;
    }

    /**
     * 计算通知发送状态。只有发布权限可以立即发布或调整发布时间
     */
    private boolean prepareDelivery(NoticeDTO dto, Notice notice, Notice existing) {
        notice.setTargetIds(buildTargetIdsString(notice.getTargetType(), dto.getTargetIds()));
        notice.setStatus(NoticeStatus.DRAFT.code);

        Date publishTime = dto.getPublishTime();
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        boolean canPublish = authentication != null && authentication.getAuthorities().stream()
                .anyMatch(authority -> PUBLISH_PERMISSION.equals(authority.getAuthority()));
        if (!canPublish) {
            Date previous = existing == null ? null : existing.getPublishTime();
            if (publishTime != null && !Objects.equals(previous, publishTime)) {
                throw new BusinessException("无权设置通知发布时间");
            }
            notice.setPublishTime(previous);
            return false;
        }

        Date now = new Date();
        if (publishTime == null || !publishTime.after(now)) {
            notice.setStatus(NoticeStatus.PUBLISHED.code);
            notice.setPublishTime(now);
            return true;
        }
        return false;
    }

    /**
     * 根据目标类型和目标ID列表，返回用于存储的字符串
     *
     * @param targetType 目标类型(1=全部用户,2=指定用户,3=指定角色,4=指定部门)
     * @param targetIds  目标ID列表
     * @return 目标ID字符串，全部用户返回 null
     */
    private String buildTargetIdsString(Integer targetType, List<Long> targetIds) {
        // 1 = 全部用户，不需要存储ID
        if (targetType == 1) {
            return null;
        }

        // 2、3、4 = 指定用户/角色/部门，必须有ID列表
        if (targetIds == null || targetIds.isEmpty()) {
            throw new BusinessException("目标对象ID列表不能为空");
        }

        // 去重并排序，转为逗号分隔字符串
        return targetIds.stream()
                .distinct()
                .sorted()
                .map(String::valueOf)
                .collect(Collectors.joining(","));
    }

    /**
     * 发布通知
     *
     * @param notice 通知实体
     */
    private void publishNotice(Notice notice) {
        List<Long> targetUserIds = resolveTargetUsers(notice);

        if (targetUserIds == null || targetUserIds.isEmpty()) {
            log.warn("通知发布成功，但没有匹配到接收用户，noticeId={}", notice.getId());
            return;
        }

        // 保存通知与用户的关联关系
        saveUserNoticeRelation(notice.getId(), targetUserIds);
    }

    /**
     * 解析通知的目标用户ID列表
     *
     * @param notice 通知实体
     * @return 目标用户ID列表
     */
    private List<Long> resolveTargetUsers(Notice notice) {
        final Integer targetType = notice.getTargetType();
        final String targetIdsStr = notice.getTargetIds();

        switch (targetType) {
            case 1: // 全部用户
                return noticeUserMapper.selectAllUserIds();

            case 2: // 指定用户
                return processIds(targetIdsStr, Function.identity());

            case 3: // 指定角色，查询角色对应的用户ID
                return processIds(targetIdsStr, noticeUserMapper::selectUserIdsByRoleIds);

            case 4: // 指定部门，查询部门对应的用户ID
                return processIds(targetIdsStr, noticeUserMapper::selectUserIdsByDeptIds);

            default:
                throw new BusinessException("未知的目标类型: " + targetType);
        }
    }

    private List<Long> processIds(String idsStr, Function<List<Long>, List<Long>> processor) {
        List<Long> result = Optional.ofNullable(idsStr)
                .filter(StringUtils::isNotBlank)
                .map(ids -> Arrays.stream(ids.split(","))
                        .map(Long::valueOf)
                        .collect(Collectors.toList()))
                .orElse(Collections.emptyList());

        return processor.apply(result);
    }

    /**
     * 保存通知与用户的关联关系
     *
     * @param noticeId 通知ID
     * @param userIds  用户ID列表
     */
    private void saveUserNoticeRelation(Long noticeId, List<Long> userIds) {
        List<NoticeUser> relations = userIds.stream().map(userId -> {
            NoticeUser relation = new NoticeUser();
            relation.setNoticeId(noticeId);
            relation.setUserId(userId);
            return relation;
        }).collect(Collectors.toList());

        if (!relations.isEmpty()) {
            noticeUserMapper.insert(relations);
        }
    }
}
