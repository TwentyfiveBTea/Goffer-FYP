package com.mi.goffer.service;

import com.mi.goffer.dto.req.KnowledgeDraftReqDTO;
import com.mi.goffer.dto.resp.KnowledgeDocumentRespDTO;
import com.mi.goffer.dto.resp.KnowledgeDraftRespDTO;
import com.mi.goffer.dto.resp.KnowledgePreviewRespDTO;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/20
 * @Description: 知识文档上传预览与草稿管理
 */
public interface KnowledgeDocumentService {

    /**
     * 批量校验并切分，不写入存储。
     */
    List<KnowledgePreviewRespDTO> preview(List<MultipartFile> files);

    /**
     * 保存单份已确认岗位的草稿或返回重复提示。
     */
    KnowledgeDraftRespDTO save(MultipartFile file, KnowledgeDraftReqDTO request);

    /**
     * 列出未删除文档的版本。
     */
    List<KnowledgeDocumentRespDTO> list();

    /**
     * 读取指定版本的原文和实际保留的切片。
     */
    KnowledgePreviewRespDTO detail(long id);
}
