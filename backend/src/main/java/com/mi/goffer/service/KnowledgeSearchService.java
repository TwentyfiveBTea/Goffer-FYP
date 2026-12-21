package com.mi.goffer.service;

import com.mi.goffer.dto.req.KnowledgeSearchReqDTO;
import com.mi.goffer.dto.resp.KnowledgeSearchRespDTO;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/21
 * @Description: 管理端与模拟面试共用的岗位知识检索
 */
public interface KnowledgeSearchService {

    /**
     * 检索指定岗位及通用知识，空库与无命中均返回空列表。
     */
    KnowledgeSearchRespDTO search(KnowledgeSearchReqDTO request);
}
