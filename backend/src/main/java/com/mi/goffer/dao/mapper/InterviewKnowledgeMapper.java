package com.mi.goffer.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mi.goffer.dao.entity.InterviewKnowledgeDO;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * @Author: TwentyFiveBTea
 * @Date: 2026/4/1 11:48
 * @Description: 面试知识点访问层接口
 */
@Mapper
public interface InterviewKnowledgeMapper extends BaseMapper<InterviewKnowledgeDO> {

    // 兼容旧导入记录；新版切片仅在所属文档正式启用后可见。
    String SEARCHABLE = """
            FROM interview_knowledge k
            LEFT JOIN knowledge_documents d ON d.document_id = k.document_id
            WHERE k.embedding_status = 1
              AND (k.document_id IS NULL OR (d.is_active AND NOT d.is_deleted AND d.status = 2))
            """;

    /**
     * 同一条记录保存知识内容和向量，避免写入不完整的知识点。
     *
     * @param item 知识点
     * @param vector pgvector 向量文本
     */
    @Insert("""
            INSERT INTO interview_knowledge
                (knowledge_id, category, sub_category, chunk_title, chunk_content, create_time, embedding,
                 document_id, chunk_index, chunk_hash, character_count, embedding_status)
            VALUES (#{item.knowledgeId}, #{item.category}, #{item.subCategory}, #{item.chunkTitle},
                    #{item.chunkContent}, CURRENT_TIMESTAMP, CAST(#{vector} AS vector),
                    #{item.documentId}, #{item.chunkIndex}, #{item.chunkHash}, #{item.characterCount}, 1)
            """)
    void insertWithVector(@Param("item") InterviewKnowledgeDO item, @Param("vector") String vector);

    /**
     * 判断知识库是否有可检索的向量。
     *
     * @return 存在向量时返回 true
     */
    @Select("SELECT EXISTS (SELECT 1 " + SEARCHABLE + ")")
    boolean hasEmbeddings();

    /**
     * 按余弦距离升序检索维度匹配的知识点。
     *
     * @param vector pgvector 向量文本
     * @param limit 最大返回条数
     * @return 按相似度排序的知识点
     */
    @Select("""
            SELECT k.knowledge_id, k.category, k.sub_category, k.chunk_title, k.chunk_content, k.create_time
            """ + SEARCHABLE + """
              AND vector_dims(k.embedding) = vector_dims(CAST(#{vector} AS vector))
            ORDER BY k.embedding <=> CAST(#{vector} AS vector), k.knowledge_id
            LIMIT #{limit}
            """)
    List<InterviewKnowledgeDO> searchByVector(@Param("vector") String vector, @Param("limit") int limit);
}
