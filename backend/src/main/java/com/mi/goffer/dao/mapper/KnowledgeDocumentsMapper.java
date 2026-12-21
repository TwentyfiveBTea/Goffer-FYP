package com.mi.goffer.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mi.goffer.dao.entity.KnowledgeDocumentsDO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/20
 * @Description: 知识文档版本数据访问层接口
 */
@Mapper
public interface KnowledgeDocumentsMapper extends BaseMapper<KnowledgeDocumentsDO> {

    /**
     * 获得当前生效版本，用于提交前的并发校验。
     */
    @Select("SELECT document_id FROM knowledge_documents WHERE document_group_id = #{groupId} AND is_active")
    Long activeId(long groupId);

    /**
     * 包括回收站中的版本，避免复用版本号。
     */
    @Select("SELECT coalesce(max(version), 0) FROM knowledge_documents WHERE document_name = #{name}")
    int latestVersion(String name);
}
