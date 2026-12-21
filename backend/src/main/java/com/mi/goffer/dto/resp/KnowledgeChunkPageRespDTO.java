package com.mi.goffer.dto.resp;

import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;

import java.util.List;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/21
 * @Description: 知识切片分页结果
 */
@Getter
@AllArgsConstructor
@EqualsAndHashCode
public class KnowledgeChunkPageRespDTO {

    /**
     * 切片总数
     */
    private final long total;

    /**
     * 当前页切片列表
     */
    private final List<KnowledgeChunkRespDTO> items;
}
