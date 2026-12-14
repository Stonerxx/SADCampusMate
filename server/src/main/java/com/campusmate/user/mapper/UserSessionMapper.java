package com.campusmate.user.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.campusmate.user.entity.UserSession;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface UserSessionMapper extends BaseMapper<UserSession> {
}
