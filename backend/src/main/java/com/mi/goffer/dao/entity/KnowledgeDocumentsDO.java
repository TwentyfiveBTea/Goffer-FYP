package com.mi.goffer.dao.entity;

import com.baomidou.mybatisplus.annotation.*;
import com.baomidou.mybatisplus.extension.handlers.JacksonTypeHandler;
import com.mi.goffer.common.enums.JobDirectionEnum;
import com.mi.goffer.common.enums.KnowledgeDocumentStatusEnum;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Date;
import java.util.Map;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/20
 * @Description: 知识文档版本实体类
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
@TableName(value = "knowledge_documents", autoResultMap = true)
public class KnowledgeDocumentsDO {

    /**
     * 知识文档版本ID
     */
    @TableId(type = IdType.ASSIGN_ID)
    private Long documentId;

    /**
     * 文档版本分组ID
     */
    private Long documentGroupId;

    /**
     * 版本号
     */
    private Integer version;

    /**
     * 文档名称
     */
    private String documentName;

    /**
     * 原文格式
     */
    private String fileType;

    /**
     * 原文字节数
     */
    private Long fileSize;

    /**
     * 文件内容摘要
     */
    private String fileHash;

    /**
     * 私有桶对象键
     */
    private String filePath;

    /**
     * 知识分类
     */
    private String category;

    /**
     * 适用岗位
     */
    private JobDirectionEnum jobDirection;

    /**
     * 切分策略
     */
    private String chunkStrategy;

    /**
     * 切分配置
     */
    @TableField(typeHandler = JacksonTypeHandler.class)
    private Map<String, Object> chunkConfig;

    /**
     * 切片数量
     */
    private Integer chunkCount;

    /**
     * 向量模型
     */
    private String embeddingModel;

    /**
     * 向量维度
     */
    private Integer embeddingDimension;

    /**
     * 版本状态
     */
    private KnowledgeDocumentStatusEnum status;

    /**
     * 是否参与检索
     */
    private Boolean isActive;

    /**
     * 是否逻辑删除
     */
    private Boolean isDeleted;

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
