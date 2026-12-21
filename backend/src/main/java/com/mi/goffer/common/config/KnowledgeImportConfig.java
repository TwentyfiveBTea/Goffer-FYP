package com.mi.goffer.common.config;

import lombok.Getter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/21
 * @Description: 知识导入并发、队列与向量请求容量
 */
@Getter
@Component
public class KnowledgeImportConfig {

    private final int workers;
    private final int queueSize;
    private final int batchSize;
    private final int tokenBudget;

    /**
     * 兼容旧的目录导入配置，单批最多十条。
     */
    public KnowledgeImportConfig(@Value("${knowledge.import.workers:2}") int workers,
                                 @Value("${knowledge.import.queue-size:20}") int queueSize,
                                 @Value("${knowledge.import.batch-size:10}") int batchSize,
                                 @Value("${knowledge.import.token-budget:8192}") int tokenBudget) {
        this.workers = Math.clamp(workers, 1, 2);
        this.queueSize = Math.clamp(queueSize, 1, 20);
        this.batchSize = Math.clamp(batchSize, 1, 10);
        this.tokenBudget = Math.max(1, tokenBudget);
    }
}
