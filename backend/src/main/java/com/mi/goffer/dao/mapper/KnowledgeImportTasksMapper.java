package com.mi.goffer.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mi.goffer.dao.entity.KnowledgeImportTasksDO;
import org.apache.ibatis.annotations.Mapper;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/20
 * @Description: 知识导入任务数据访问层接口
 */
@Mapper
public interface KnowledgeImportTasksMapper extends BaseMapper<KnowledgeImportTasksDO> {
}
