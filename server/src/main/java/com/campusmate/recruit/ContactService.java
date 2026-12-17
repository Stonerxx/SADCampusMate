package com.campusmate.recruit;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.campusmate.common.error.BizException;
import com.campusmate.common.error.ErrorCode;
import com.campusmate.recruit.dto.ContactMemberDTO;
import com.campusmate.recruit.dto.ContactsDTO;
import com.campusmate.recruit.entity.Membership;
import com.campusmate.recruit.enums.MembershipStatus;
import com.campusmate.recruit.mapper.MembershipMapper;
import com.campusmate.user.entity.User;
import com.campusmate.user.entity.UserContact;
import com.campusmate.user.mapper.UserContactMapper;
import com.campusmate.user.mapper.UserMapper;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 团队联系方式（SEC-3）：user_contact 表唯一的服务端读取方。
 * - 只有「同一帖 ACTIVE 成员」能拿到联系方式，且按对方的逐项可见开关返回；
 * - 其他 Service/Controller 不允许直接读 user_contact（01-domain-model.md §3.2）；
 * - 关系结束后本服务查不到 ACTIVE membership，自然返回 403（03 §5）。
 */
@Service
public class ContactService {

    private final MembershipMapper membershipMapper;
    private final UserMapper userMapper;
    private final UserContactMapper userContactMapper;

    public ContactService(MembershipMapper membershipMapper, UserMapper userMapper,
                          UserContactMapper userContactMapper) {
        this.membershipMapper = membershipMapper;
        this.userMapper = userMapper;
        this.userContactMapper = userContactMapper;
    }

    /**
     * GET /team-posts/{id}/contacts 的数据源。viewer 必须是该帖 ACTIVE 成员。
     */
    public ContactsDTO contactsForPost(long teamPostId, long viewerId) {
        List<Membership> members = requireActiveMembership(teamPostId, viewerId);
        return build(members);
    }

    /**
     * 详情页的 contactStatus（viewer 已确认为 ACTIVE 成员的前提下）：
     * AVAILABLE=至少一名成员公开了联系方式；NOT_SHARED=全员隐藏（D14）。
     */
    public String contactStatus(long teamPostId) {
        List<Membership> members = membershipMapper.selectList(new LambdaQueryWrapper<Membership>()
                .eq(Membership::getTeamPostId, teamPostId)
                .eq(Membership::getStatus, MembershipStatus.ACTIVE));
        List<Long> memberIds = members.stream().map(Membership::getUserId).toList();
        if (memberIds.isEmpty()) {
            return "NOT_SHARED";
        }
        List<UserContact> contacts = userContactMapper.selectBatchIds(memberIds);
        boolean anyVisible = contacts.stream().anyMatch(c ->
                Boolean.TRUE.equals(c.getPhoneVisible()) && c.getPhone() != null
                        || Boolean.TRUE.equals(c.getQqVisible()) && c.getQq() != null);
        return anyVisible ? "AVAILABLE" : "NOT_SHARED";
    }

    private List<Membership> requireActiveMembership(long teamPostId, long viewerId) {
        Membership mine = membershipMapper.selectOne(new LambdaQueryWrapper<Membership>()
                .eq(Membership::getTeamPostId, teamPostId)
                .eq(Membership::getUserId, viewerId)
                .eq(Membership::getStatus, MembershipStatus.ACTIVE));
        if (mine == null) {
            throw new BizException(ErrorCode.FORBIDDEN, "仅团队成员可查看联系方式");
        }
        return membershipMapper.selectList(new LambdaQueryWrapper<Membership>()
                .eq(Membership::getTeamPostId, teamPostId)
                .eq(Membership::getStatus, MembershipStatus.ACTIVE)
                .orderByAsc(Membership::getJoinedAt));
    }

    private ContactsDTO build(List<Membership> members) {
        List<Long> memberIds = members.stream().map(Membership::getUserId).toList();
        Map<Long, User> users = userMapper.selectBatchIds(memberIds).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
        Map<Long, UserContact> contacts = userContactMapper.selectBatchIds(memberIds).stream()
                .collect(Collectors.toMap(UserContact::getUserId, Function.identity()));

        List<ContactMemberDTO> list = new ArrayList<>();
        boolean anyVisible = false;
        for (Membership m : members) {
            User u = users.get(m.getUserId());
            UserContact c = contacts.get(m.getUserId());
            String phone = c != null && Boolean.TRUE.equals(c.getPhoneVisible()) ? c.getPhone() : null;
            String qq = c != null && Boolean.TRUE.equals(c.getQqVisible()) ? c.getQq() : null;
            anyVisible = anyVisible || phone != null || qq != null;
            list.add(new ContactMemberDTO(m.getUserId(),
                    u == null ? "未知用户" : u.getNickname(), m.getRole().name(), phone, qq));
        }
        return new ContactsDTO(anyVisible ? "AVAILABLE" : "NOT_SHARED", list);
    }
}
