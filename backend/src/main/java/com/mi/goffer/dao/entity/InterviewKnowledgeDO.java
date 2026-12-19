package com.mi.goffer.dao.entity;

import com.baomidou.mybatisplus.annotation.*;
import com.mi.goffer.common.enums.EmbeddingStatusEnum;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;

import java.util.Date;

/**
 * @Author: TwentyFiveBTea
 * @Date: 2026/4/1 10:00
 * @Description: 面试知识点实体类
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
@TableName("interview_knowledge")
public class InterviewKnowledgeDO {

    /**
     * 知识点id
     */
    @TableId(type = IdType.ASSIGN_ID)
    private Long knowledgeId;

    /**
     * 所属分类：如 Java 基础、Java 并发、JVM、MySQL 等
     */
    private String category;

    /**
     * 子分类
     */
    private String subCategory;

    /**
     * 知识点题目
     */
    private String chunkTitle;

    /**
     * 知识点内容
     */
    private String chunkContent;

    /**
     * 来源文档版本ID
     */
    private Long documentId;

    /**
     * 版本内切片序号
     */
    private Integer chunkIndex;

    /**
     * 切片摘要
     */
    private String chunkHash;

    /**
     * 切片字符数
     */
    private Integer characterCount;

    /**
     * 向量化状态
     */
    private EmbeddingStatusEnum embeddingStatus;

    /**
     * 失败原因
     */
    @ToString.Exclude
    private String errorMessage;

    /**
     * 创建时间
     */
    @TableField(fill = FieldFill.INSERT)
    private Date createTime;

    /**
     * 更新时间
     */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Date updateTime;
}
