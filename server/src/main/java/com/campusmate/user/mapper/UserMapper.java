package com.campusmate.user.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.campusmate.user.entity.User;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface UserMapper extends BaseMapper<User> {
}
