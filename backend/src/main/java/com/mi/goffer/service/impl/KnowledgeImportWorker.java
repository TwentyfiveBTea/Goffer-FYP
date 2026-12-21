package com.mi.goffer.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.mi.goffer.common.config.KnowledgeImportConfig;
import com.mi.goffer.common.convention.exception.ClientException;
import com.mi.goffer.common.enums.EmbeddingStatusEnum;
import com.mi.goffer.common.enums.KnowledgeTaskStatusEnum;
import com.mi.goffer.dao.entity.InterviewKnowledgeDO;
import com.mi.goffer.dao.entity.KnowledgeImportTasksDO;
import com.mi.goffer.dao.mapper.InterviewKnowledgeMapper;
import com.mi.goffer.dao.mapper.KnowledgeDocumentsMapper;
import com.mi.goffer.dao.mapper.KnowledgeImportTasksMapper;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/21
 * @Description: 单机持久化知识导入队列，远程模型请求在数据库事务外执行
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class KnowledgeImportWorker {

    private final KnowledgeImportConfig config;
    private final KnowledgeImportTasksMapper tasks;
    private final KnowledgeDocumentsMapper documents;
    private final InterviewKnowledgeMapper chunks;
    private final KnowledgeImportState state;
    private final KnowledgeEmbeddingClient client;
    private ScheduledExecutorService workers;

    @Value("${langchain4j.open-ai.embedding-model.model-name}")
    private String model;

    /**
     * 单机启动时恢复上次中断的任务，工作线程仅从数据库领取任务。
     */
    @EventListener(ApplicationReadyEvent.class)
    public void start() {
        tasks.recover();
        workers = Executors.newScheduledThreadPool(config.getWorkers(),
                Thread.ofPlatform().daemon().name("knowledge-import-", 1).factory());
        for (int i = 0; i < config.getWorkers(); i++) {
            workers.scheduleWithFixedDelay(this::poll, 0, 30, TimeUnit.SECONDS);
        }
    }

    /**
     * 提交成功后立即唤醒，定时检查仅用于启动恢复和漏发补偿。
     */
    @TransactionalEventListener
    public void submitted(KnowledgeImportTasksDO task) {
        if (workers != null && !workers.isShutdown()) {
            workers.execute(this::poll);
        }
    }

    private void poll() {
        try {
            while (!Thread.currentThread().isInterrupted()) {
                KnowledgeImportTasksDO task = state.claim();
                if (task == null) {
                    return;
                }
                process(task);
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException ex) {
            log.error("知识任务调度失败，异常类型 {}", ex.getClass().getSimpleName());
        }
    }

    /**
     * 完成一个版本后再发布。模型请求失败时停止本轮，避免后续批次重复触发限流。
     */
    private void process(KnowledgeImportTasksDO task) throws InterruptedException {
        long taskId = task.getTaskId();
        try {
            if (!model.equals(documents.selectById(task.getDocumentId()).getEmbeddingModel())) {
                throw new ClientException("模型已变更，请重新保存草稿");
            }
            state.reuse(taskId);
            while (running(taskId)) {
                List<InterviewKnowledgeDO> batch = chunks.selectList(Wrappers.<InterviewKnowledgeDO>lambdaQuery()
                        .eq(InterviewKnowledgeDO::getDocumentId, task.getDocumentId())
                        .eq(InterviewKnowledgeDO::getEmbeddingStatus, EmbeddingStatusEnum.PENDING)
                        .orderByAsc(InterviewKnowledgeDO::getChunkIndex).last("LIMIT " + config.getBatchSize()));
                if (batch.isEmpty()) {
                    state.finish(taskId, null);
                    return;
                }
                embed(taskId, batch);
            }
        } catch (ClientException ex) {
            state.finish(taskId, ex.getErrorMessage());
        } catch (RuntimeException ex) {
            log.error("知识导入任务 {} 写入失败，异常类型 {}", taskId, ex.getClass().getSimpleName());
            state.finish(taskId, "导入或发布失败，原版本保持不变，请重试");
        }
    }

    /**
     * 以 UTF-8 字节数保守估算输入上界，超长切片单独标错，避免静默截断代码。
     */
    private void embed(long taskId, List<InterviewKnowledgeDO> batch) throws InterruptedException {
        List<Long> ids = new ArrayList<>();
        List<String> inputs = new ArrayList<>();
        int used = 0;
        for (InterviewKnowledgeDO chunk : batch) {
            String text = chunk.getSubCategory() + "\n" + chunk.getChunkTitle() + "\n" + chunk.getChunkContent();
            int size = text.getBytes(StandardCharsets.UTF_8).length + 2;
            if (size > config.getTokenBudget()) {
                state.fail(taskId, List.of(chunk.getKnowledgeId()), "切片超出向量输入预算，请缩短正文后重新切分");
                continue;
            }
            if (used + size > config.getTokenBudget()) {
                break;
            }
            used += size;
            ids.add(chunk.getKnowledgeId());
            inputs.add(text);
        }
        if (ids.isEmpty()) {
            return;
        }
        try {
            List<List<Double>> vectors = client.embed(model, inputs, () -> running(taskId));
            if (!vectors.isEmpty()) {
                state.complete(taskId, ids, vectors);
            }
        } catch (ClientException ex) {
            // 只标记实际请求过的切片，其余保持未处理状态。
            state.fail(taskId, ids, ex.getErrorMessage());
            throw ex;
        }
    }

    private boolean running(long taskId) {
        return !Thread.currentThread().isInterrupted()
                && tasks.selectById(taskId).getStatus() == KnowledgeTaskStatusEnum.RUNNING;
    }

    @PreDestroy
    public void stop() {
        if (workers != null) {
            workers.shutdownNow();
        }
    }
}
