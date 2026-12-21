package com.mi.goffer.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.mi.goffer.common.convention.exception.ClientException;
import com.mi.goffer.common.enums.EmbeddingStatusEnum;
import com.mi.goffer.common.enums.KnowledgeDocumentStatusEnum;
import com.mi.goffer.common.enums.KnowledgeTaskStatusEnum;
import com.mi.goffer.dao.entity.InterviewKnowledgeDO;
import com.mi.goffer.dao.entity.KnowledgeDocumentsDO;
import com.mi.goffer.dao.entity.KnowledgeImportTasksDO;
import com.mi.goffer.dao.mapper.InterviewKnowledgeMapper;
import com.mi.goffer.dao.mapper.KnowledgeDocumentsMapper;
import com.mi.goffer.dao.mapper.KnowledgeImportTasksMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;
import java.util.List;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/21
 * @Description: 知识导入任务领取、切片进度及原子发布的事务边界
 */
@Component
@RequiredArgsConstructor
public class KnowledgeImportState {

    private final KnowledgeImportTasksMapper tasks;
    private final KnowledgeDocumentsMapper documents;
    private final InterviewKnowledgeMapper chunks;

    /**
     * 在短事务内锁定任务，以任务状态判断迟到响应是否可以写入。
     */
    KnowledgeImportTasksDO lock(long id) {
        return tasks.selectOne(Wrappers.<KnowledgeImportTasksDO>lambdaQuery()
                .eq(KnowledgeImportTasksDO::getTaskId, id).last("FOR UPDATE"));
    }

    /**
     * 先提交领取状态，后续处理异常仍可基于任务编号结束或恢复。
     */
    @Transactional
    public KnowledgeImportTasksDO claim() {
        Long id = tasks.nextPending();
        if (id == null) {
            return null;
        }
        KnowledgeImportTasksDO task = tasks.selectById(id);
        task.setStatus(KnowledgeTaskStatusEnum.RUNNING);
        if (task.getStartTime() == null) {
            task.setStartTime(new Date());
        }
        tasks.updateById(task);
        return task;
    }

    /**
     * 从已完成版本复用相同输入的向量，不覆盖重试或恢复前已成功的切片。
     */
    @Transactional
    public void reuse(long taskId) {
        KnowledgeImportTasksDO task = lock(taskId);
        if (task.getStatus() != KnowledgeTaskStatusEnum.RUNNING) {
            return;
        }
        KnowledgeDocumentsDO doc = documents.selectById(task.getDocumentId());
        KnowledgeDocumentsDO source = documents.selectOne(Wrappers.<KnowledgeDocumentsDO>lambdaQuery()
                .eq(KnowledgeDocumentsDO::getDocumentGroupId, doc.getDocumentGroupId())
                .eq(KnowledgeDocumentsDO::getEmbeddingModel, doc.getEmbeddingModel())
                .eq(KnowledgeDocumentsDO::getStatus, KnowledgeDocumentStatusEnum.READY)
                .eq(KnowledgeDocumentsDO::getIsDeleted, false)
                .isNotNull(KnowledgeDocumentsDO::getEmbeddingDimension)
                .orderByDesc(KnowledgeDocumentsDO::getVersion).last("LIMIT 1"));
        if (source == null) {
            return;
        }
        int dimension = doc.getEmbeddingDimension() == null ? source.getEmbeddingDimension() : doc.getEmbeddingDimension();
        int count = chunks.reuse(doc.getDocumentId(), dimension);
        if (count > 0) {
            doc.setEmbeddingDimension(dimension);
            documents.updateById(doc);
            task.setSuccessCount(task.getSuccessCount() + count);
            tasks.updateById(task);
        }
    }

    /**
     * 每批向量和进度共同提交。任务取消后丢弃整批返回。
     */
    @Transactional
    public void complete(long taskId, List<Long> ids, List<List<Double>> vectors) {
        KnowledgeImportTasksDO task = lock(taskId);
        if (task.getStatus() != KnowledgeTaskStatusEnum.RUNNING) {
            return;
        }
        KnowledgeDocumentsDO doc = documents.selectById(task.getDocumentId());
        int dimension = vectors.getFirst().size();
        if (doc.getEmbeddingDimension() == null) {
            doc.setEmbeddingDimension(dimension);
            documents.updateById(doc);
        } else if (doc.getEmbeddingDimension() != dimension) {
            throw new ClientException("向量维度与当前文档不一致");
        }
        for (int i = 0; i < ids.size(); i++) {
            if (chunks.complete(ids.get(i), vectors.get(i).toString()) != 1) {
                throw new ClientException("切片状态已变化，无法保存向量");
            }
        }
        task.setSuccessCount(task.getSuccessCount() + ids.size());
        tasks.updateById(task);
    }

    /**
     * 对请求中的失败切片记录可展示原因。
     */
    @Transactional
    public void fail(long taskId, List<Long> ids, String reason) {
        KnowledgeImportTasksDO task = lock(taskId);
        if (task.getStatus() != KnowledgeTaskStatusEnum.RUNNING) {
            return;
        }
        int count = chunks.update(Wrappers.<InterviewKnowledgeDO>lambdaUpdate()
                .eq(InterviewKnowledgeDO::getDocumentId, task.getDocumentId())
                .eq(InterviewKnowledgeDO::getEmbeddingStatus, EmbeddingStatusEnum.PENDING)
                .in(InterviewKnowledgeDO::getKnowledgeId, ids)
                .set(InterviewKnowledgeDO::getEmbeddingStatus, EmbeddingStatusEnum.FAILED)
                .set(InterviewKnowledgeDO::getErrorMessage, reason)
                .set(InterviewKnowledgeDO::getUpdateTime, new Date()));
        task.setFailedCount(task.getFailedCount() + count);
        task.setErrorMessage(reason);
        tasks.updateById(task);
    }

    /**
     * 发布和任务完成必须处于同一事务，任何失败均保留原有生效版本。
     */
    @Transactional
    public void finish(long taskId, String error) {
        KnowledgeImportTasksDO task = lock(taskId);
        if (task.getStatus() != KnowledgeTaskStatusEnum.RUNNING) {
            return;
        }
        if (error == null && task.getTotalCount().equals(task.getSuccessCount())) {
            publish(documents.selectById(task.getDocumentId()));
            task.setStatus(KnowledgeTaskStatusEnum.COMPLETED);
        } else {
            markFailed(task.getDocumentId());
            boolean partial = task.getSuccessCount() > 0 && task.getSuccessCount() < task.getTotalCount();
            task.setStatus(partial ? KnowledgeTaskStatusEnum.PARTIAL_FAILURE : KnowledgeTaskStatusEnum.FAILED);
            if (error != null) {
                task.setErrorMessage(error);
            }
        }
        task.setFinishTime(new Date());
        tasks.updateById(task);
    }

    /**
     * 仅切换当前版本组，先释放唯一索引再启用目标版本。
     */
    void publish(KnowledgeDocumentsDO doc) {
        if (doc.getIsDeleted() || doc.getChunkCount() == 0 || doc.getEmbeddingDimension() == null
                || chunks.validCount(doc.getDocumentId(), doc.getEmbeddingDimension()) != doc.getChunkCount()) {
            throw new ClientException("向量记录不完整，无法发布");
        }
        documents.update(Wrappers.<KnowledgeDocumentsDO>lambdaUpdate()
                .eq(KnowledgeDocumentsDO::getDocumentGroupId, doc.getDocumentGroupId())
                .eq(KnowledgeDocumentsDO::getIsActive, true)
                .set(KnowledgeDocumentsDO::getIsActive, false)
                .set(KnowledgeDocumentsDO::getUpdateTime, new Date()));
        doc.setStatus(KnowledgeDocumentStatusEnum.READY);
        doc.setIsActive(true);
        documents.updateById(doc);
    }

    void markFailed(long id) {
        documents.update(Wrappers.<KnowledgeDocumentsDO>lambdaUpdate()
                .eq(KnowledgeDocumentsDO::getDocumentId, id)
                .set(KnowledgeDocumentsDO::getStatus, KnowledgeDocumentStatusEnum.FAILED)
                .set(KnowledgeDocumentsDO::getUpdateTime, new Date()));
    }
}
