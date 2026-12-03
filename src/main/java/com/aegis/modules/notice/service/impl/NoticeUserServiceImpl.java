package com.aegis.modules.notice.service.impl;

import com.aegis.common.constant.CommonConstants;
import com.aegis.common.domain.vo.PageVO;
import com.aegis.common.exception.BusinessException;
import com.aegis.modules.notice.domain.dto.NoticeUserDTO;
import com.aegis.modules.notice.domain.entity.NoticeUser;
import com.aegis.modules.notice.domain.vo.NoticeVO;
import com.aegis.modules.notice.mapper.NoticeUserMapper;
import com.aegis.modules.notice.service.NoticeUserService;
import com.aegis.utils.PageUtils;
import com.aegis.utils.SecurityUtils;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;

/**
 * 通知用户业务实现层
 *
 * @author xuesong.lei
 * @since 2025-09-16
 */
@Service
@RequiredArgsConstructor
public class NoticeUserServiceImpl implements NoticeUserService {

    private static final int READ_FLAG = 1;

    private final NoticeUserMapper noticeUserMapper;

    @Override
    public PageVO<NoticeVO> pageList(NoticeUserDTO dto) {
        final Long userId = SecurityUtils.getUserId();

        return PageUtils.of(dto).paging(noticeUserMapper.pageList(dto, userId));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public NoticeVO detail(Long id) {
        Long userId = SecurityUtils.getUserId();

        // 详情与列表使用相同的可见条件，确认是当前用户收到的已发布通知后再标记已读
        NoticeVO notice = noticeUserMapper.selectReceivedNotice(id, userId);
        if (notice == null) {
            throw new BusinessException("通知不存在");
        }

        Date readTime = new Date();
        LambdaUpdateWrapper<NoticeUser> updateWrapper = new LambdaUpdateWrapper<>();
        updateWrapper.eq(NoticeUser::getNoticeId, id)
                .eq(NoticeUser::getUserId, userId)
                .set(NoticeUser::getReadFlag, READ_FLAG)
                .set(NoticeUser::getReadTime, readTime);

        noticeUserMapper.update(updateWrapper);

        notice.setReadFlag(READ_FLAG);
        notice.setReadTime(readTime);
        return notice;
    }

    @Override
    public Long unreadCount() {
        LambdaQueryWrapper<NoticeUser> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(NoticeUser::getUserId, SecurityUtils.getUserId())
                .eq(NoticeUser::getReadFlag, CommonConstants.NORMAL_STATUS);

        return noticeUserMapper.selectCount(queryWrapper);
    }
}
