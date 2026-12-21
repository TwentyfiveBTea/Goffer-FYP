package com.mi.goffer.dto.req;

import com.mi.goffer.common.enums.JobDirectionEnum;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/21
 * @Description: 手动录入或修改单条知识，文档所属岗位及分类在编辑时不可更改
 */
@Getter
@Setter
public class KnowledgeChunkReqDTO {

    /**
     * 岗位方向
     */
    @NotNull
    private JobDirectionEnum jobDirection;

    /**
     * 知识分类
     */
    @NotBlank
    @Size(max = 255)
    private String category;

    /**
     * 知识子分类
     */
    @NotNull
    @Size(max = 255)
    private String subCategory;

    /**
     * 切片标题
     */
    @NotBlank
    @Size(max = 8192)
    private String title;

    /**
     * 切片正文
     */
    @NotBlank
    @Size(max = 10485760)
    private String content;
}
