package com.mi.goffer.dto.req;

import com.mi.goffer.common.enums.JobDirectionEnum;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.util.Map;
import java.util.Set;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/20
 * @Description: 草稿元数据与基于当前预览序号的切片调整
 */
@Getter
@Setter
public class KnowledgeDraftReqDTO {

    /**
     * 知识分类
     */
    @NotBlank
    @Size(max = 255)
    private String category;

    /**
     * 岗位方向
     */
    @NotNull
    private JobDirectionEnum jobDirection;

    /**
     * 排除的预览切片序号
     */
    @NotNull
    private Set<Integer> excluded;

    /**
     * 以预览切片序号为键的修改内容
     */
    @NotNull
    private Map<Integer, @NotBlank String> edits;

    /**
     * 版本冲突确认标识
     */
    private String confirmation;
}
