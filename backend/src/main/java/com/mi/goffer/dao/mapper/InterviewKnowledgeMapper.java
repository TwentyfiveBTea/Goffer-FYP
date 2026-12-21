package com.mi.goffer.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mi.goffer.dao.entity.InterviewKnowledgeDO;
import com.mi.goffer.dto.resp.KnowledgeChunkRespDTO;
import com.mi.goffer.dto.resp.KnowledgeHitRespDTO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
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

    /**
     * 明确归属岗位的生效文档才参与检索。预检与排序共享相同的筛选条件。
     */
    String SEARCHABLE = """
            FROM interview_knowledge k JOIN knowledge_documents d ON d.document_id = k.document_id
            WHERE d.is_active AND NOT d.is_deleted AND d.status = 2 AND k.embedding_status = 1
              AND d.job_direction IN (#{job}, 0) AND d.embedding_model = #{model}
              AND d.embedding_dimension = vector_dims(k.embedding) AND vector_norm(k.embedding) > 0
            <if test="category != null">AND k.category = #{category}</if>
            """;

    /**
     * 无候选时跳过远程向量请求。
     */
    @Options(timeout = 2)
    @Select("<script>SELECT EXISTS (SELECT 1 " + SEARCHABLE + ")</script>")
    boolean hasEmbeddings(@Param("job") int job, @Param("category") String category, @Param("model") String model);

    /**
     * 先按岗位、模型和向量维度筛选，再排序取前 K 条。只对入选切片读取正文。
     */
    @Options(timeout = 2)
    @Select("""
            <script>
            WITH ranked AS MATERIALIZED (
                SELECT k.knowledge_id,
                       1 - (k.embedding &lt;=> CAST(#{vector} AS vector)) AS similarity
            """ + SEARCHABLE + """
                  AND d.embedding_dimension = #{dimension}
                ORDER BY similarity DESC, k.knowledge_id LIMIT #{limit}
            )
            SELECT k.knowledge_id::text AS id, d.document_id::text AS document_id, d.document_name AS name,
                   d.version, CASE d.job_direction WHEN 1 THEN 'BACKEND' WHEN 2 THEN 'FRONTEND' ELSE 'COMMON' END AS job_direction,
                   k.category, k.sub_category, k.chunk_title AS title, left(k.chunk_content, 1500) AS content,
                   length(k.chunk_content) > 1500 AS truncated, r.similarity
            FROM ranked r JOIN interview_knowledge k USING (knowledge_id)
            JOIN knowledge_documents d ON d.document_id = k.document_id
            WHERE r.similarity >= #{threshold}
            ORDER BY r.similarity DESC, k.knowledge_id
            </script>
            """)
    List<KnowledgeHitRespDTO> searchByVector(@Param("job") int job, @Param("category") String category,
                                              @Param("model") String model, @Param("vector") String vector,
                                              @Param("dimension") int dimension, @Param("threshold") double threshold,
                                              @Param("limit") int limit);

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
                  AND (d.chunk_config - 'selection' - 'edited' - 'baseVersion')
                    = (target.chunk_config - 'selection' - 'edited' - 'baseVersion')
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

    String ACTIVE_FILTER = """
            FROM interview_knowledge k JOIN knowledge_documents d ON d.document_id = k.document_id
            WHERE d.is_active AND NOT d.is_deleted AND d.status = 2 AND k.embedding_status = 1
            <if test="job != null">AND d.job_direction = #{job}</if>
            <if test="doc != null">AND d.document_id = #{doc}</if>
            <if test="keyword != ''">
              AND strpos(lower(concat_ws(' ', k.category, k.sub_category, k.chunk_title, k.chunk_content)),
                         lower(#{keyword})) > 0
            </if>
            """;

    /**
     * 统计符合当前筛选条件的生效切片。
     */
    @Select("<script>SELECT count(*) " + ACTIVE_FILTER + "</script>")
    long countActive(@Param("keyword") String keyword, @Param("job") Integer job, @Param("doc") Long doc);

    /**
     * 列表不加载完整向量和正文，使用切片序号稳定分页。
     */
    @Select("""
            <script>
            SELECT k.knowledge_id::text AS id, d.document_id::text AS document_id, d.document_name AS name, d.version,
                   CASE d.job_direction WHEN 1 THEN 'BACKEND' WHEN 2 THEN 'FRONTEND' ELSE 'COMMON' END AS job_direction,
                   k.category, k.sub_category, k.chunk_title AS title, left(k.chunk_content, 160) AS excerpt,
                   k.character_count AS characters, d.chunk_strategy = 'MANUAL' AS manual,
                   coalesce((d.chunk_config -> 'edited') @> to_jsonb(k.chunk_index), false) AS edited
            """ + ACTIVE_FILTER + """
            ORDER BY d.document_id DESC, k.chunk_index LIMIT #{size} OFFSET #{offset}
            </script>
            """)
    List<KnowledgeChunkRespDTO> activePage(@Param("keyword") String keyword, @Param("job") Integer job,
                                           @Param("doc") Long doc, @Param("size") int size, @Param("offset") long offset);
}
