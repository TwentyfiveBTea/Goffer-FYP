package com.mi.goffer.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mi.goffer.dao.entity.VitalSignsDO;
import org.apache.ibatis.annotations.Mapper;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/20
 * @Description: 生理监测记录数据访问层接口
 */
@Mapper
public interface VitalSignsMapper extends BaseMapper<VitalSignsDO> {
}
