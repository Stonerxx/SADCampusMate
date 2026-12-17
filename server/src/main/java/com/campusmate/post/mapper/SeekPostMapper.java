package com.campusmate.post.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.campusmate.post.entity.SeekPost;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface SeekPostMapper extends BaseMapper<SeekPost> {

    /** 行锁读取（02-state-machines.md §4.1）。必须在事务内调用。 */
    @Select("SELECT * FROM seek_post WHERE id = #{id} FOR UPDATE")
    SeekPost selectByIdForUpdate(@Param("id") long id);
}
