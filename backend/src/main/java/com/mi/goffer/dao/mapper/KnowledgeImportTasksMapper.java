package com.mi.goffer.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mi.goffer.dao.entity.KnowledgeImportTasksDO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/20
 * @Description: 知识导入任务数据访问层接口
 */
@Mapper
public interface KnowledgeImportTasksMapper extends BaseMapper<KnowledgeImportTasksDO> {

    /**
     * 序列化本机管理操作的短事务，确保队列容量和版本组互斥。
     */
    @Select("SELECT count(*) FROM pg_advisory_xact_lock(40721, 4)")
    int lockQueue();

    /**
     * 多个工作线程按提交顺序领取不同任务。
     */
    @Select("""
            SELECT task_id FROM knowledge_import_tasks WHERE status = 0
            ORDER BY create_time, task_id LIMIT 1 FOR UPDATE SKIP LOCKED
            """)
    Long nextPending();

    /**
     * 检查同组是否已有任务。
     */
    @Select("""
            SELECT EXISTS (SELECT 1 FROM knowledge_import_tasks t JOIN knowledge_documents d
              ON d.document_id = t.document_id WHERE d.document_group_id = #{groupId} AND t.status IN (0, 1))
            """)
    boolean busy(long groupId);

    /**
     * 单机重启后继续领取中断任务，保留已持久化的切片结果。
     */
    @Update("UPDATE knowledge_import_tasks SET status = 0, update_time = now() WHERE status = 1")
    int recover();
}
