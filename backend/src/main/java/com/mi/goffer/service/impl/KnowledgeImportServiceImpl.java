package com.mi.goffer.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.mi.goffer.common.config.KnowledgeImportConfig;
import com.mi.goffer.common.convention.exception.ClientException;
import com.mi.goffer.common.enums.EmbeddingStatusEnum;
import com.mi.goffer.common.enums.KnowledgeDocumentStatusEnum;
import com.mi.goffer.common.enums.KnowledgeTaskStatusEnum;
import com.mi.goffer.common.enums.KnowledgeTaskTypeEnum;
import com.mi.goffer.dao.entity.InterviewKnowledgeDO;
import com.mi.goffer.dao.entity.KnowledgeDocumentsDO;
import com.mi.goffer.dao.entity.KnowledgeImportTasksDO;
import com.mi.goffer.dao.mapper.InterviewKnowledgeMapper;
import com.mi.goffer.dao.mapper.KnowledgeDocumentsMapper;
import com.mi.goffer.dao.mapper.KnowledgeImportTasksMapper;
import com.mi.goffer.dto.resp.KnowledgeProgressRespDTO;
import com.mi.goffer.dto.resp.KnowledgeTaskRespDTO;
import com.mi.goffer.service.KnowledgeImportService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/21
 * @Description: 导入任务提交、重试、取消与文档版本管理
 */
@Service
@RequiredArgsConstructor
public class KnowledgeImportServiceImpl implements KnowledgeImportService {

    private final KnowledgeDocumentsMapper documents;
    private final KnowledgeImportTasksMapper tasks;
    private final InterviewKnowledgeMapper chunks;
    private final KnowledgeImportConfig config;
    private final KnowledgeImportState state;
    private final ApplicationEventPublisher events;

    @Value("${langchain4j.open-ai.embedding-model.model-name}")
    private String model;

    /**
     * 仅允许草稿首次提交。
     */
    @Override
    @Transactional
    public String submit(long documentId) {
        tasks.lockQueue();
        KnowledgeDocumentsDO doc = available(documentId);
        if (doc.getStatus() != KnowledgeDocumentStatusEnum.DRAFT) {
            throw new ClientException("仅草稿可提交，请在导入任务中查看进度或重试");
        }
        return enqueue(doc);
    }

    /**
     * 重试生成新任务编号，旧任务的迟到响应不能覆盖新结果。
     */
    @Override
    @Transactional
    public String retry(long taskId) {
        tasks.lockQueue();
        KnowledgeImportTasksDO previous = latest(taskId);
        KnowledgeDocumentsDO doc = available(previous.getDocumentId());
        if (!retryable(previous) || doc.getStatus() != KnowledgeDocumentStatusEnum.FAILED) {
            throw new ClientException("当前任务不可重试");
        }
        return enqueue(doc);
    }

    /**
     * 队列容量检查、失败切片重置和任务创建在同一事务内完成。
     */
    private String enqueue(KnowledgeDocumentsDO doc) {
        if (tasks.selectCount(Wrappers.<KnowledgeImportTasksDO>lambdaQuery()
                .eq(KnowledgeImportTasksDO::getStatus, KnowledgeTaskStatusEnum.PENDING)) >= config.getQueueSize()) {
            throw new ClientException("等待队列已满，请稍后重试");
        }
        Long active = documents.activeId(doc.getDocumentGroupId());
        Object base = doc.getChunkConfig().get("baseVersion");
        boolean basedOnVersion = doc.getChunkConfig().containsKey("baseVersion") || "MANUAL".equals(doc.getChunkStrategy());
        if ((basedOnVersion && !Objects.equals(base, Objects.toString(active, null)))
                || (!basedOnVersion && active != null && documents.selectById(active).getChunkConfig().containsKey("edited"))) {
            throw new ClientException("生效版本已改变，为避免覆盖手工修改，请从当前版本重新操作");
        }
        long id = doc.getDocumentId();
        if (doc.getChunkCount() < 1 || chunks.selectCount(Wrappers.<InterviewKnowledgeDO>lambdaQuery()
                .eq(InterviewKnowledgeDO::getDocumentId, id)) != doc.getChunkCount().longValue()) {
            throw new ClientException("切片数量异常，请重新核对文档");
        }
        chunks.update(Wrappers.<InterviewKnowledgeDO>lambdaUpdate()
                .eq(InterviewKnowledgeDO::getDocumentId, id)
                .eq(InterviewKnowledgeDO::getEmbeddingStatus, EmbeddingStatusEnum.FAILED)
                .set(InterviewKnowledgeDO::getEmbeddingStatus, EmbeddingStatusEnum.PENDING)
                .set(InterviewKnowledgeDO::getErrorMessage, null));
        int ready = doc.getEmbeddingDimension() == null ? 0 : chunks.validCount(id, doc.getEmbeddingDimension());
        KnowledgeImportTasksDO task = KnowledgeImportTasksDO.builder().documentId(id)
                .taskType(KnowledgeTaskTypeEnum.IMPORT).status(KnowledgeTaskStatusEnum.PENDING)
                .totalCount(doc.getChunkCount()).successCount(ready).failedCount(0).build();
        tasks.insert(task);
        doc.setStatus(KnowledgeDocumentStatusEnum.PROCESSING);
        documents.updateById(doc);
        events.publishEvent(task);
        return task.getTaskId().toString();
    }

    /**
     * 取消不删除已成功的切片，重试时从剩余部分继续。
     */
    @Override
    @Transactional
    public void cancel(long taskId) {
        tasks.lockQueue();
        KnowledgeImportTasksDO task = state.lock(taskId);
        if (task == null || (task.getStatus() != KnowledgeTaskStatusEnum.RUNNING
                && task.getStatus() != KnowledgeTaskStatusEnum.PENDING)) {
            throw new ClientException("任务已经结束");
        }
        task.setStatus(KnowledgeTaskStatusEnum.CANCELLED);
        task.setFinishTime(new Date());
        task.setErrorMessage("管理员已取消，重试时保留已成功的切片");
        tasks.updateById(task);
        state.markFailed(task.getDocumentId());
    }

    /**
     * 同一版本保留历次任务统计，只有最新任务可查看当前切片或重试。
     */
    @Override
    public List<KnowledgeTaskRespDTO> list() {
        List<KnowledgeImportTasksDO> history = tasks.selectList(Wrappers.<KnowledgeImportTasksDO>lambdaQuery()
                .orderByDesc(KnowledgeImportTasksDO::getCreateTime, KnowledgeImportTasksDO::getTaskId));
        if (history.isEmpty()) {
            return List.of();
        }
        Set<Long> ids = history.stream().map(KnowledgeImportTasksDO::getDocumentId).collect(Collectors.toSet());
        var docs = documents.selectByIds(ids).stream()
                .collect(Collectors.toMap(KnowledgeDocumentsDO::getDocumentId, Function.identity()));
        Set<Long> seen = new HashSet<>();
        List<KnowledgeTaskRespDTO> result = new ArrayList<>();
        for (KnowledgeImportTasksDO task : history) {
            KnowledgeDocumentsDO doc = docs.get(task.getDocumentId());
            boolean current = seen.add(task.getDocumentId());
            result.add(new KnowledgeTaskRespDTO(task.getTaskId().toString(), task.getDocumentId().toString(),
                    doc.getDocumentName(), doc.getVersion(), task.getStatus(), task.getTotalCount(),
                    task.getSuccessCount(), task.getFailedCount(), task.getErrorMessage(), task.getCreateTime(),
                    task.getStartTime(), task.getFinishTime(), current, current && retryable(task) && !doc.getIsDeleted()));
        }
        return result;
    }

    /**
     * 仅返回进度字段，不读取原文和向量。
     */
    @Override
    public List<KnowledgeProgressRespDTO> progress(long taskId) {
        long id = latest(taskId).getDocumentId();
        return chunks.selectList(Wrappers.<InterviewKnowledgeDO>lambdaQuery()
                .select(InterviewKnowledgeDO::getChunkIndex, InterviewKnowledgeDO::getChunkTitle,
                        InterviewKnowledgeDO::getEmbeddingStatus, InterviewKnowledgeDO::getErrorMessage)
                .eq(InterviewKnowledgeDO::getDocumentId, id).orderByAsc(InterviewKnowledgeDO::getChunkIndex))
                .stream().map(c -> new KnowledgeProgressRespDTO(c.getChunkIndex(), c.getChunkTitle(),
                        c.getEmbeddingStatus(), c.getErrorMessage())).toList();
    }

    /**
     * 只允许重新启用已完整导入的版本。
     */
    @Override
    @Transactional
    public void activate(long documentId) {
        tasks.lockQueue();
        KnowledgeDocumentsDO doc = available(documentId);
        if (doc.getStatus() != KnowledgeDocumentStatusEnum.READY || doc.getIsActive()) {
            throw new ClientException("只能启用已完成且未生效的版本");
        }
        state.publish(doc);
    }

    /**
     * 停用仅影响检索，不删除文档或向量。
     */
    @Override
    @Transactional
    public void deactivate(long documentId) {
        tasks.lockQueue();
        KnowledgeDocumentsDO doc = available(documentId);
        if (!doc.getIsActive()) {
            throw new ClientException("该版本已停用");
        }
        doc.setIsActive(false);
        documents.updateById(doc);
    }

    private KnowledgeDocumentsDO available(long id) {
        KnowledgeDocumentsDO doc = documents.selectById(id);
        if (doc == null || doc.getIsDeleted()) {
            throw new ClientException("文档不存在或已删除");
        }
        if (tasks.busy(doc.getDocumentGroupId())) {
            throw new ClientException("同一文档已有导入任务，请等待完成或取消");
        }
        if (!doc.getIsActive() && !model.equals(doc.getEmbeddingModel())) {
            throw new ClientException("向量模型已变更，请使用当前模型重新保存草稿");
        }
        return doc;
    }

    private KnowledgeImportTasksDO latest(long id) {
        KnowledgeImportTasksDO task = tasks.selectById(id);
        if (task == null || tasks.selectCount(Wrappers.<KnowledgeImportTasksDO>lambdaQuery()
                .eq(KnowledgeImportTasksDO::getDocumentId, task.getDocumentId())
                .gt(KnowledgeImportTasksDO::getTaskId, id)) > 0) {
            throw new ClientException("请查看该文档版本的最新任务");
        }
        return task;
    }

    private boolean retryable(KnowledgeImportTasksDO task) {
        return switch (task.getStatus()) {
            case FAILED, PARTIAL_FAILURE, CANCELLED -> true;
            default -> false;
        };
    }
}
