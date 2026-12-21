package com.mi.goffer.dto.resp;

import com.mi.goffer.common.enums.KnowledgeTaskStatusEnum;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;

import java.util.Date;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/21
 * @Description: 导入任务的版本、进度和可用操作
 */
@Getter
@AllArgsConstructor
@EqualsAndHashCode
public class KnowledgeTaskRespDTO {

    /**
     * 导入任务标识
     */
    private final String id;

    /**
     * 文档版本标识
     */
    private final String documentId;

    /**
     * 文档名称
     */
    private final String name;

    /**
     * 文档版本号
     */
    private final int version;

    /**
     * 导入任务状态
     */
    private final KnowledgeTaskStatusEnum status;

    /**
     * 切片总数
     */
    private final int total;

    /**
     * 成功切片数
     */
    private final int success;

    /**
     * 失败切片数
     */
    private final int failed;

    /**
     * 失败原因
     */
    private final String error;

    /**
     * 创建时间
     */
    private final Date createdAt;

    /**
     * 开始时间
     */
    private final Date startedAt;

    /**
     * 结束时间
     */
    private final Date finishedAt;

    /**
     * 是否为最新任务
     */
    private final boolean latest;

    /**
     * 是否允许重试
     */
    private final boolean retryable;
}
