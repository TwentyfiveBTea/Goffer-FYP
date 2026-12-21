package com.mi.goffer.dto.req;

import com.mi.goffer.common.enums.JobDirectionEnum;
import jakarta.validation.constraints.*;
import lombok.Getter;
import lombok.Setter;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/21
 * @Description: 按面试岗位测试知识检索
 */
@Getter
@Setter
public class KnowledgeSearchReqDTO {

    /**
     * 检索问题
     */
    @NotBlank
    @Size(max = 2048)
    private String query;

    /**
     * 面试岗位，通用仅检索通用文档
     */
    @NotNull
    private JobDirectionEnum jobDirection;

    /**
     * 一级分类，留空时不限
     */
    @Size(max = 255)
    private String category;

    /**
     * 最多返回的切片数
     */
    @NotNull
    @Min(1)
    @Max(20)
    private Integer topK = 3;

    /**
     * 余弦相似度下限，包含边界
     */
    @NotNull
    @DecimalMin("-1")
    @DecimalMax("1")
    private Double threshold = 0.0;
}
