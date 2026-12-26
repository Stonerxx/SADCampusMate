package com.campusmate.user;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.campusmate.common.error.BizException;
import com.campusmate.common.error.ErrorCode;
import com.campusmate.common.security.ContentSafetyService;
import com.campusmate.common.util.JsonUtil;
import com.campusmate.post.MatchService;
import com.campusmate.user.dto.ContactRequest;
import com.campusmate.user.dto.MeDTO;
import com.campusmate.user.dto.MyContactDTO;
import com.campusmate.user.dto.UpdateMeRequest;
import com.campusmate.user.entity.User;
import com.campusmate.user.entity.UserContact;
import com.campusmate.user.entity.UserSkill;
import com.campusmate.user.entity.UserSession;
import com.campusmate.user.enums.UserRole;
import com.campusmate.user.enums.UserStatus;
import com.campusmate.user.mapper.UserContactMapper;
import com.campusmate.user.mapper.UserMapper;
import com.campusmate.user.mapper.UserSessionMapper;
import com.campusmate.user.mapper.UserSkillMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;

/**
 * 个人资料、技能、联系方式（UC-20 / UC-04）。
 * 注意：本类读 user_contact 只服务于「本人」，组队场景的联系方式必须走 ContactService（SEC-3）。
 */
@Service
public class UserService {

    private static final Logger log = LoggerFactory.getLogger(UserService.class);

    private final UserMapper userMapper;
    private final UserSkillMapper userSkillMapper;
    private final UserContactMapper userContactMapper;
    private final ContentSafetyService contentSafety;
    private final JsonUtil json;

    public UserService(UserMapper userMapper, UserSkillMapper userSkillMapper,
                       UserContactMapper userContactMapper, ContentSafetyService contentSafety,
                       JsonUtil json) {
        this.userMapper = userMapper;
        this.userSkillMapper = userSkillMapper;
        this.userContactMapper = userContactMapper;
        this.contentSafety = contentSafety;
        this.json = json;
    }

    /**
     * 按 openid 取用户，不存在则建号（登录无感建号，00-architecture.md §4.1）。
     */
    @Transactional
    public User getOrCreateByOpenid(String openid) {
        User user = userMapper.selectOne(new LambdaQueryWrapper<User>().eq(User::getOpenid, openid));
        if (user == null) {
            user = new User();
            user.setOpenid(openid);
            user.setRole(UserRole.STUDENT);
            user.setNickname(defaultNickname(openid));
            user.setStatus(UserStatus.ACTIVE);
            userMapper.insert(user);
            log.info("新建用户 id={}", user.getId());
        }
        return user;
    }

    public MeDTO me(long userId) {
        User user = getRequired(userId);
        List<String> skills = userSkillMapper.selectList(
                        new LambdaQueryWrapper<UserSkill>().eq(UserSkill::getUserId, userId))
                .stream().map(UserSkill::getSkillName).toList();
        boolean profileCompleted = !user.getNickname().startsWith("微信用户")
                && StringUtils.hasText(user.getGrade())
                && StringUtils.hasText(user.getMajor())
                && !skills.isEmpty();
        return new MeDTO(user.getId(), user.getNickname(), user.getRole(),
                user.getGrade(), user.getMajor(), skills,
                json.readStringList(user.getTimeSlots()), profileCompleted);
    }

    @Transactional
    public MeDTO updateMe(long userId, UpdateMeRequest req) {
        // 内容安全检查在事务外做的原则见 02-state-machines.md §8.1；本地 mock 无网络调用，
        // 接入微信 msgSecCheck 后需把检查移到 Controller 事务外。
        contentSafety.check(req.nickname(), "nickname");
        User user = getRequired(userId);
        user.setNickname(req.nickname().trim());
        user.setGrade(trimToNull(req.grade()));
        user.setMajor(trimToNull(req.major()));
        // timeSlots：null=不改（PATCH 语义）；空数组=清空；否则校验后覆盖（预填新帖，不覆盖旧帖）
        if (req.timeSlots() != null) {
            user.setTimeSlots(json.write(normalizeSlots(req.timeSlots())));
        }
        userMapper.updateById(user);
        return me(userId);
    }

    @Transactional
    public MeDTO replaceSkills(long userId, List<String> skills) {
        getRequired(userId);
        List<String> deduped = skills.stream().map(String::trim).filter(StringUtils::hasText).distinct().toList();
        userSkillMapper.delete(new LambdaQueryWrapper<UserSkill>().eq(UserSkill::getUserId, userId));
        for (String skill : deduped) {
            UserSkill s = new UserSkill();
            s.setUserId(userId);
            s.setSkillName(skill);
            userSkillMapper.insert(s);
        }
        return me(userId);
    }

    public MyContactDTO getContact(long userId) {
        getRequired(userId);
        UserContact c = userContactMapper.selectById(userId);
        if (c == null) {
            return new MyContactDTO(userId, null, null, false, false);
        }
        return new MyContactDTO(userId, c.getPhone(), c.getQq(), c.getPhoneVisible(), c.getQqVisible());
    }

    @Transactional
    public MyContactDTO updateContact(long userId, ContactRequest req) {
        getRequired(userId);
        String phone = trimToNull(req.phone());
        String qq = trimToNull(req.qq());
        if (Boolean.TRUE.equals(req.phoneVisible()) && phone == null) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "公开手机号前请先填写手机号");
        }
        if (Boolean.TRUE.equals(req.qqVisible()) && qq == null) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "公开 QQ 前请先填写 QQ");
        }
        UserContact c = userContactMapper.selectById(userId);
        if (c == null) {
            c = new UserContact();
            c.setUserId(userId);
            c.setPhone(phone);
            c.setQq(qq);
            c.setPhoneVisible(req.phoneVisible());
            c.setQqVisible(req.qqVisible());
            c.setUpdatedAt(LocalDateTime.now());
            userContactMapper.insert(c);
        } else {
            c.setPhone(phone);
            c.setQq(qq);
            c.setPhoneVisible(req.phoneVisible());
            c.setQqVisible(req.qqVisible());
            c.setUpdatedAt(LocalDateTime.now());
            userContactMapper.updateById(c);
        }
        return getContact(userId);
    }

    private User getRequired(long userId) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "用户不存在");
        }
        return user;
    }

    private String defaultNickname(String openid) {
        try {
            String hex = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(openid.getBytes(StandardCharsets.UTF_8)));
            return "微信用户" + hex.substring(0, 4).toUpperCase();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }

    private String trimToNull(String s) {
        return StringUtils.hasText(s) ? s.trim() : null;
    }

    /** 时间片格式与去重（与帖子时间片同口径，03 §8.1） */
    private List<String> normalizeSlots(List<String> slots) {
        java.util.LinkedHashSet<String> result = new java.util.LinkedHashSet<>();
        for (String slot : slots) {
            if (!StringUtils.hasText(slot)) {
                continue;
            }
            String s = slot.trim();
            if (!MatchService.isValidSlot(s)) {
                throw new BizException(ErrorCode.VALIDATION_ERROR, "时间片格式不正确: " + s);
            }
            result.add(s);
        }
        return List.copyOf(result);
    }
}
