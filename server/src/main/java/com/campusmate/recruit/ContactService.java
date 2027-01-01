package com.campusmate.recruit;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.campusmate.buddy.mapper.BuddyExchangeMapper;
import com.campusmate.common.error.BizException;
import com.campusmate.common.error.ErrorCode;
import com.campusmate.recruit.dto.ContactMemberDTO;
import com.campusmate.recruit.dto.ContactsDTO;
import com.campusmate.recruit.entity.Membership;
import com.campusmate.recruit.enums.MembershipStatus;
import com.campusmate.recruit.mapper.MembershipMapper;
import com.campusmate.user.entity.User;
import com.campusmate.user.mapper.UserMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 团队联系方式（SEC-3）：user 表联系方式列唯一的服务端读取方（V4 起 user_contact 已并入 user）。
 * - 课程场景只有「同一帖 ACTIVE 成员」能拿到联系方式，且按对方的逐项可见开关返回；
 * - 其他 Service/Controller 不允许直接读 user.phone/qq（01-domain-model.md §3.2）；
 * - 关系结束后本服务查不到 ACTIVE membership，自然返回 403（03 §5）。
 */
@Service
public class ContactService {

    private final MembershipMapper membershipMapper;
    private final UserMapper userMapper;
    private final BuddyExchangeMapper exchanges;

    public ContactService(MembershipMapper membershipMapper, UserMapper userMapper, BuddyExchangeMapper exchanges) {
        this.exchanges = exchanges;
        this.membershipMapper = membershipMapper;
        this.userMapper = userMapper;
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
        List<User> users = userMapper.selectBatchIds(memberIds);
        boolean anyVisible = users.stream().anyMatch(u ->
                Boolean.TRUE.equals(u.getPhoneVisible()) && u.getPhone() != null
                        || Boolean.TRUE.equals(u.getQqVisible()) && u.getQq() != null);
        return anyVisible ? "AVAILABLE" : "NOT_SHARED";
    }

    /** 课程开关只用于队友。搭子另行逐次授权，修改号码与发起/同意交换共用行锁。 */
    public void requireBuddyChannel(long userId, String channel) {
        User user = userMapper.lockContact(userId);
        if (!"PHONE".equals(channel) && !"QQ".equals(channel)) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "请选择手机号或 QQ");
        }
        if (user == null || ("PHONE".equals(channel) ? user.getPhone() : user.getQq()) == null) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "请先在资料与隐私中填写对应号码");
        }
    }

    @Transactional(readOnly = true)
    public ContactMemberDTO buddyContact(long exchangeId, long viewer) {
        var row = exchanges.find(exchangeId);
        if (row == null || !"ACCEPTED".equals(row.status())
                || (viewer != row.authorId() && viewer != row.requesterId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "双方同意后才能查看联系方式");
        }
        long peer = viewer == row.authorId() ? row.requesterId() : row.authorId();
        User user = userMapper.selectById(peer);
        if (user == null) throw new BizException(ErrorCode.NOT_FOUND);
        return new ContactMemberDTO(peer, user.getNickname(), "BUDDY",
                "PHONE".equals(row.channel()) ? user.getPhone() : null,
                "QQ".equals(row.channel()) ? user.getQq() : null);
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

        List<ContactMemberDTO> list = new ArrayList<>();
        boolean anyVisible = false;
        for (Membership m : members) {
            User u = users.get(m.getUserId());
            String phone = u != null && Boolean.TRUE.equals(u.getPhoneVisible()) ? u.getPhone() : null;
            String qq = u != null && Boolean.TRUE.equals(u.getQqVisible()) ? u.getQq() : null;
            anyVisible = anyVisible || phone != null || qq != null;
            list.add(new ContactMemberDTO(m.getUserId(),
                    u == null ? "未知用户" : u.getNickname(), m.getRole().name(), phone, qq));
        }
        return new ContactsDTO(anyVisible ? "AVAILABLE" : "NOT_SHARED", list);
    }
}
