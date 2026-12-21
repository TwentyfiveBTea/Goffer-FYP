package com.mi.goffer.dto.resp;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/20
 * @Description: 草稿保存结果，冲突时返回待确认的版本标识
 */
public record KnowledgeDraftRespDTO(String message, String confirmation, String documentId) {
}
