package com.mi.goffer.dto.resp;

import com.mi.goffer.common.util.MarkdownChunkParser.Chunk;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;

import java.util.List;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/20
 * @Description: 文档切分预览和已保存版本的原文回显
 */
@Getter
@AllArgsConstructor
@EqualsAndHashCode
public class KnowledgePreviewRespDTO {

    /**
     * 文档名称
     */
    private final String name;

    /**
     * 知识分类
     */
    private final String category;

    /**
     * 预览切片列表
     */
    private final List<Chunk> chunks;

    /**
     * Markdown 原文
     */
    private final String markdown;
}
