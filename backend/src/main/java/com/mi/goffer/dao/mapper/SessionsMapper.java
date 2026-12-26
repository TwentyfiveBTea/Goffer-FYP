package com.mi.goffer.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mi.goffer.dao.entity.SessionsDO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * @Author: TwentyFiveBTea
 * @Date: 2026/3/12 17:21
 * @Description: 会话数据库访问层接口
 */
@Mapper
public interface SessionsMapper extends BaseMapper<SessionsDO> {

    @Select("SELECT user_id FROM users WHERE user_id = #{userId} FOR UPDATE")
    String lockOwner(@Param("userId") String userId);

    @Select("""
            SELECT coalesce(max(substring(title COLLATE "C" from '([0-9]+)$')::bigint), 0) + 1
            FROM sessions WHERE user_id = #{userId} AND mode = #{mode}
              AND starts_with(title COLLATE "C", #{prefix})
            """)
    long nextTitleNumber(@Param("userId") String userId, @Param("mode") int mode, @Param("prefix") String prefix);

}
