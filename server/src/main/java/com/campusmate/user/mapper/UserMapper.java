package com.campusmate.user.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.campusmate.user.entity.User;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface UserMapper extends BaseMapper<User> {
    @Select("SELECT id, phone, qq FROM user WHERE id=#{id} FOR UPDATE")
    User lockContact(long id);
}
