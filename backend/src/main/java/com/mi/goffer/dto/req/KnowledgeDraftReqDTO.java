package com.mi.goffer.dto.req;

import com.mi.goffer.common.enums.JobDirectionEnum;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.Map;
import java.util.Set;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/20
 * @Description: 草稿元数据与基于当前预览序号的切片调整
 */
public record KnowledgeDraftReqDTO(
        @NotBlank @Size(max = 255) String category,
        @NotNull JobDirectionEnum jobDirection,
        @NotNull Set<Integer> excluded,
        @NotNull Map<Integer, @NotBlank String> edits,
        String confirmation) {
}
