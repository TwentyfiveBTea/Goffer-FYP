package com.mi.goffer.service;

import com.mi.goffer.common.enums.JobDirectionEnum;
import com.mi.goffer.dto.req.KnowledgeChunkReqDTO;
import com.mi.goffer.dto.resp.KnowledgeChunkPageRespDTO;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/21
 * @Description: 生效知识切片查询及单题版本维护
 */
public interface KnowledgeChunkService {

    /**
     * 按岗位、文档和关键字分页检索生效切片。
     */
    KnowledgeChunkPageRespDTO list(String keyword, JobDirectionEnum job, Long documentId, int page, int size);

    /**
     * 读取当前版本完整正文。
     */
    String content(long id);

    /**
     * 新增单题或修改生效切片，返回已提交任务的文档版本编号。
     */
    String save(Long id, KnowledgeChunkReqDTO request);
}
