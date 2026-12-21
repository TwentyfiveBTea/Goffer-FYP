package com.mi.goffer.service.impl;

import com.mi.goffer.common.convention.exception.BaseException;
import com.mi.goffer.common.convention.exception.ClientException;
import com.mi.goffer.dao.mapper.InterviewKnowledgeMapper;
import com.mi.goffer.dto.req.KnowledgeSearchReqDTO;
import com.mi.goffer.dto.resp.KnowledgeHitRespDTO;
import com.mi.goffer.dto.resp.KnowledgeSearchRespDTO;
import com.mi.goffer.service.KnowledgeSearchService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/21
 * @Description: 生效切片预检及 pgvector 余弦检索
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KnowledgeSearchServiceImpl implements KnowledgeSearchService {

    private final InterviewKnowledgeMapper knowledge;
    private final KnowledgeEmbeddingClient client;

    @Value("${langchain4j.open-ai.embedding-model.model-name}")
    private String model;

    @Override
    public KnowledgeSearchRespDTO search(KnowledgeSearchReqDTO request) {
        long start = System.nanoTime();
        int job = request.getJobDirection().getCode();
        String category = request.getCategory();
        category = category == null || category.isBlank() ? null : category.strip();
        try {
            boolean searchable = knowledge.hasEmbeddings(job, category, model);
            List<KnowledgeHitRespDTO> items = List.of();
            if (searchable) {
                List<Double> vector = client.query(model, request.getQuery().strip());
                items = knowledge.searchByVector(job, category, model, vector.toString(), vector.size(),
                        request.getThreshold(), request.getTopK());
            }
            return new KnowledgeSearchRespDTO(items, TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start), searchable);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new BaseException("知识检索已中断，请重试");
        } catch (IOException | ClientException | DataAccessException ex) {
            log.warn("知识检索失败，岗位 {}，异常类型 {}", job, ex.getClass().getSimpleName());
            throw new BaseException("知识检索暂不可用，请检查向量服务和数据库连接");
        }
    }
}
