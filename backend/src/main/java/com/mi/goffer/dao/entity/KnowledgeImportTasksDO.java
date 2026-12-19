package com.mi.goffer.dao.entity;

import com.baomidou.mybatisplus.annotation.*;
import com.mi.goffer.common.enums.KnowledgeTaskStatusEnum;
import com.mi.goffer.common.enums.KnowledgeTaskTypeEnum;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;

import java.util.Date;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/20
 * @Description: 知识导入任务实体类
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
@TableName("knowledge_import_tasks")
public class KnowledgeImportTasksDO {

    /**
     * 知识导入任务ID
     */
    @TableId(type = IdType.ASSIGN_ID)
    private Long taskId;

    /**
     * 文档版本ID
     */
    private Long documentId;

    /**
     * 任务类型
     */
    private KnowledgeTaskTypeEnum taskType;

    /**
     * 任务状态
     */
    private KnowledgeTaskStatusEnum status;

    /**
     * 切片总数
     */
    private Integer totalCount;

    /**
     * 成功数量
     */
    private Integer successCount;

    /**
     * 失败数量
     */
    private Integer failedCount;

    /**
     * 失败原因
     */
    @ToString.Exclude
    private String errorMessage;

    /**
     * 开始时间
     */
    private Date startTime;

    /**
     * 结束时间
     */
    private Date finishTime;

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
