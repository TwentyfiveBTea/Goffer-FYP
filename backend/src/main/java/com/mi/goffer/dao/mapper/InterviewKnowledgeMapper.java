package com.mi.goffer.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mi.goffer.dao.entity.InterviewKnowledgeDO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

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

    /**
     * 仅复用同组已就绪版本中模型、切分配置和实际输入相同的向量。
     */
    @Update("""
            WITH source AS (
                SELECT DISTINCT ON (k.chunk_hash) k.chunk_hash, k.embedding
                FROM interview_knowledge k
                JOIN knowledge_documents d ON d.document_id = k.document_id
                JOIN knowledge_documents target ON target.document_id = #{documentId}
                WHERE d.document_group_id = target.document_group_id AND NOT d.is_deleted AND d.status = 2
                  AND d.embedding_model = target.embedding_model AND d.chunk_strategy = target.chunk_strategy
                  AND (d.chunk_config - 'selection') = (target.chunk_config - 'selection')
                  AND k.embedding_status = 1 AND vector_dims(k.embedding) = d.embedding_dimension
                  AND d.embedding_dimension = #{dimension}
                ORDER BY k.chunk_hash, d.version DESC
            )
            UPDATE interview_knowledge dest
            SET embedding = source.embedding, embedding_status = 1, error_message = NULL, update_time = now()
            FROM source WHERE dest.document_id = #{documentId}
              AND dest.embedding_status = 0 AND dest.chunk_hash = source.chunk_hash
            """)
    int reuse(@Param("documentId") long documentId, @Param("dimension") int dimension);

    /**
     * 写入单条已校验的向量。
     */
    @Update("""
            UPDATE interview_knowledge SET embedding = CAST(#{vector} AS vector), embedding_status = 1,
              error_message = NULL, update_time = now()
            WHERE knowledge_id = #{id} AND embedding_status = 0
            """)
    int complete(@Param("id") long id, @Param("vector") String vector);

    /**
     * 发布前验证所有向量实际维度。
     */
    @Select("""
            SELECT count(*) FROM interview_knowledge WHERE document_id = #{documentId}
            AND embedding_status = 1 AND vector_dims(embedding) = #{dimension}
            """)
    int validCount(@Param("documentId") long documentId, @Param("dimension") int dimension);
}
