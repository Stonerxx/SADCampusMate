package com.campusmate.buddy.mapper;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;

@Mapper
public interface BuddyExchangeMapper {
    record Row(long id, long postId, long requesterId, long authorId, String channel, String status) {}
    record Summary(long id, long postId, String description, String nickname, boolean incoming,
                   String channel, String status, LocalDateTime createdAt) {}

    @Select("SELECT status FROM buddy_post WHERE id=#{postId} FOR UPDATE")
    String lockPost(long postId);

    @Insert("INSERT INTO buddy_contact_exchange(post_id, requester_id, channel) VALUES(#{postId},#{userId},#{channel})")
    void insert(@Param("postId") long postId, @Param("userId") long userId, @Param("channel") String channel);

    @Select("SELECT LAST_INSERT_ID()")
    long insertedId();

    @Select("""
            SELECT e.id, e.post_id, e.requester_id, p.author_id, e.channel, e.status
            FROM buddy_contact_exchange e JOIN buddy_post p ON p.id=e.post_id WHERE e.id=#{id}
            """)
    Row find(long id);

    @Select("""
            <script>
            SELECT e.id, e.post_id, LEFT(p.description, 80) AS description, u.nickname,
                   (p.author_id=#{viewer}) AS incoming, e.channel, e.status, e.created_at
            FROM buddy_contact_exchange e JOIN buddy_post p ON p.id=e.post_id
            JOIN user u ON u.id=IF(p.author_id=#{viewer}, e.requester_id, p.author_id)
            WHERE (p.author_id=#{viewer} OR e.requester_id=#{viewer})
            <if test="postId != null">AND e.post_id=#{postId}</if>
            <if test="id != null">AND e.id=#{id}</if>
            ORDER BY e.id DESC
            </script>
            """)
    Page<Summary> list(Page<Summary> page, @Param("viewer") long viewer,
                       @Param("postId") Long postId, @Param("id") Long id);

    @Update("UPDATE buddy_contact_exchange SET status=#{next} WHERE id=#{id} AND status=#{expected}")
    int transition(@Param("id") long id, @Param("expected") String expected, @Param("next") String next);

    @Update("UPDATE buddy_contact_exchange SET status='REVOKED' WHERE post_id=#{postId} AND status='PENDING'")
    void closePending(long postId);

    // 换号或删除时，新号码不能继承之前的授权。待处理时仅申请人已授权。
    @Update("""
            UPDATE buddy_contact_exchange e JOIN buddy_post p ON p.id=e.post_id
            SET e.status='REVOKED'
            WHERE e.channel=#{channel} AND e.active_flag=1
              AND (e.requester_id=#{userId} OR (e.status='ACCEPTED' AND p.author_id=#{userId}))
            """)
    void revokeChanged(@Param("userId") long userId, @Param("channel") String channel);
}
