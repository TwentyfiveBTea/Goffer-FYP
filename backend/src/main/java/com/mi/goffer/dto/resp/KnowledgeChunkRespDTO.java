package com.mi.goffer.dto.resp;

import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/21
 * @Description: 生效切片列表行，返回来源版本和内容摘要
 */
@Getter
@AllArgsConstructor
@EqualsAndHashCode
public class KnowledgeChunkRespDTO {

    /**
     * 切片标识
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
     * 岗位方向
     */
    private final String jobDirection;

    /**
     * 知识分类
     */
    private final String category;

    /**
     * 知识子分类
     */
    private final String subCategory;

    /**
     * 切片标题
     */
    private final String title;

    /**
     * 切片内容摘要
     */
    private final String excerpt;

    /**
     * 切片字符数
     */
    private final int characters;

    /**
     * 是否手动录入
     */
    private final boolean manual;

    /**
     * 是否经过编辑
     */
    private final boolean edited;
}
