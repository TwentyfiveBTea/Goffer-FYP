package com.mi.goffer.dto.resp;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/21
 * @Description: 生效知识切片的检索命中结果
 */
@Getter
@AllArgsConstructor
public class KnowledgeHitRespDTO {

    /**
     * 切片标识
     */
    private final String id;

    /**
     * 文档版本标识
     */
    private final String documentId;

    /**
     * 来源文档
     */
    private final String name;

    /**
     * 来源版本号
     */
    private final int version;

    /**
     * 文档所属岗位
     */
    private final String jobDirection;

    /**
     * 一级分类
     */
    private final String category;

    /**
     * 二级分类
     */
    private final String subCategory;

    /**
     * 题目标题
     */
    private final String title;

    /**
     * 参考正文，最多1500个字符
     */
    private final String content;

    /**
     * 正文是否截断
     */
    private final boolean truncated;

    /**
     * 余弦相似度
     */
    private final double similarity;
}
