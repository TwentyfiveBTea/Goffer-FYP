package com.mi.goffer.dto.resp;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.List;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/21
 * @Description: 知识检索结果及耗时
 */
@Getter
@AllArgsConstructor
public class KnowledgeSearchRespDTO {

    /**
     * 按余弦相似度降序排列的切片
     */
    private final List<KnowledgeHitRespDTO> items;

    /**
     * 包括向量请求在内的检索耗时（毫秒）
     */
    private final long elapsedMs;

    /**
     * 是否存在符合岗位、分类和模型条件的候选切片
     */
    private final boolean searchable;
}
