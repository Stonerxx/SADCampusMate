package com.campusmate.notify.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.campusmate.notify.entity.UserSubscription;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface UserSubscriptionMapper extends BaseMapper<UserSubscription> {

    /** 授权计数累加（一次授权一次下发，03 §7.2）；(user_id, template_id) 唯一索引兜底。 */
    @Insert("INSERT INTO user_subscription (user_id, template_id, remaining_count, last_authorized_at, updated_at) "
            + "VALUES (#{userId}, #{templateId}, #{remainingCount}, #{lastAuthorizedAt}, NOW(3)) "
            + "ON DUPLICATE KEY UPDATE remaining_count = remaining_count + VALUES(remaining_count), "
            + "last_authorized_at = VALUES(last_authorized_at), updated_at = NOW(3)")
    int upsertAdd(UserSubscription subscription);

    /** 发送成功后扣减（条件更新防并发超扣，02-state-machines.md §8）。 */
    @Update("UPDATE user_subscription SET remaining_count = remaining_count - 1, updated_at = NOW(3) "
            + "WHERE user_id = #{userId} AND template_id = #{templateId} AND remaining_count > 0")
    int decrement(@Param("userId") long userId, @Param("templateId") String templateId);
}
