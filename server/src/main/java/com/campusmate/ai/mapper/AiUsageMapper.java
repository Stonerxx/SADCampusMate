package com.campusmate.ai.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.campusmate.ai.entity.AiUsage;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface AiUsageMapper extends BaseMapper<AiUsage> {

    /**
     * MySQL 命名锁（每日配额防并发超发）：锁与「连接」绑定，
     * 获取与释放必须在同一连接上 → 调用方方法需 @Transactional（02-state-machines.md §8）。
     */
    @Select("SELECT GET_LOCK(#{name}, #{timeout})")
    Integer getLock(@Param("name") String name, @Param("timeout") int timeout);

    @Select("SELECT RELEASE_LOCK(#{name})")
    Integer releaseLock(@Param("name") String name);
}
