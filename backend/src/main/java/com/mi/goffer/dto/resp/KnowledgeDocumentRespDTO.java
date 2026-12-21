package com.mi.goffer.dto.resp;

import com.mi.goffer.common.enums.JobDirectionEnum;
import com.mi.goffer.common.enums.KnowledgeDocumentStatusEnum;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;

import java.util.Date;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/20
 * @Description: 知识文档版本摘要，长整型标识按字符串返回
 */
@Getter
@AllArgsConstructor
@EqualsAndHashCode
public class KnowledgeDocumentRespDTO {

    /**
     * 文档版本标识
     */
    private final String id;

    /**
     * 文档名称
     */
    private final String name;

    /**
     * 文档版本号
     */
    private final int version;

    /**
     * 知识分类
     */
    private final String category;

    /**
     * 岗位方向
     */
    private final JobDirectionEnum jobDirection;

    /**
     * 切片数量
     */
    private final int chunkCount;

    /**
     * 文件大小（字节）
     */
    private final long size;

    /**
     * 文档状态
     */
    private final KnowledgeDocumentStatusEnum status;

    /**
     * 创建时间
     */
    private final Date createdAt;

    /**
     * 是否为当前生效版本
     */
    private final boolean active;

    /**
     * 是否手动录入
     */
    private final boolean manual;

    /**
     * 是否经过编辑
     */
    private final boolean edited;

    /**
     * 是否覆盖已有编辑
     */
    private final boolean replacesEdits;
}
