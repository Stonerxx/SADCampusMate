package com.campusmate.post.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.campusmate.post.entity.TeamPost;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface TeamPostMapper extends BaseMapper<TeamPost> {

    /**
     * 行锁读取（02-state-machines.md §4.1）：名额事务与状态转换都先锁帖子行再校验。
     * 必须在事务内调用，否则锁立即释放。
     */
    @Select("SELECT * FROM team_post WHERE id = #{id} FOR UPDATE")
    TeamPost selectByIdForUpdate(@Param("id") long id);
}
