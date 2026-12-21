package com.mi.goffer.dto.resp;

import com.mi.goffer.common.util.MarkdownChunkParser.Chunk;

import java.util.List;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/20
 * @Description: 文档切分预览和已保存版本的原文回显
 */
public record KnowledgePreviewRespDTO(String name, String category, List<Chunk> chunks, String markdown) {
}
