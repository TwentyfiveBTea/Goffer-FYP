package com.mi.goffer.service.impl;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.mi.goffer.common.config.KnowledgeImportConfig;
import com.mi.goffer.common.convention.exception.ClientException;
import com.mi.goffer.common.enums.EmbeddingStatusEnum;
import com.mi.goffer.common.enums.JobDirectionEnum;
import com.mi.goffer.common.enums.KnowledgeDocumentStatusEnum;
import com.mi.goffer.common.util.KnowledgeMarkdownReader;
import com.mi.goffer.common.util.KnowledgeStorage;
import com.mi.goffer.dao.entity.InterviewKnowledgeDO;
import com.mi.goffer.dao.entity.KnowledgeDocumentsDO;
import com.mi.goffer.dao.mapper.InterviewKnowledgeMapper;
import com.mi.goffer.dao.mapper.KnowledgeDocumentsMapper;
import com.mi.goffer.dao.mapper.KnowledgeImportTasksMapper;
import com.mi.goffer.dto.req.KnowledgeChunkReqDTO;
import com.mi.goffer.dto.resp.KnowledgeChunkPageRespDTO;
import com.mi.goffer.service.KnowledgeChunkService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/21
 * @Description: 生效知识查询、手动录入及保留历史的切片修订
 */
@Service
@RequiredArgsConstructor
public class KnowledgeChunkServiceImpl implements KnowledgeChunkService {

    static final String MANUAL_PREFIX = "手动录入-";
    private final KnowledgeDocumentsMapper documents;
    private final InterviewKnowledgeMapper chunks;
    private final KnowledgeImportTasksMapper tasks;
    private final KnowledgeVersionWriter writer;
    private final KnowledgeMarkdownReader reader;
    private final KnowledgeStorage storage;
    private final KnowledgeImportConfig config;

    @Value("${langchain4j.open-ai.embedding-model.model-name}")
    private String model;

    /**
     * 仅展示当前可检索的文档版本。
     */
    @Override
    public KnowledgeChunkPageRespDTO list(String keyword, JobDirectionEnum job, Long documentId, int page, int size) {
        if (page < 1 || size < 1 || size > 100 || keyword.length() > 255) {
            throw new ClientException("页码、每页条数或关键字长度超出范围");
        }
        Integer code = job == null ? null : job.getCode();
        String text = keyword.strip();
        long total = chunks.countActive(text, code, documentId);
        return new KnowledgeChunkPageRespDTO(total, total == 0 ? List.of()
                : chunks.activePage(text, code, documentId, size, (long) (page - 1) * size));
    }

    /**
     * 阻止旧页面访问已失效或已删除的切片。
     */
    @Override
    public String content(long id) {
        InterviewKnowledgeDO row = chunks.selectById(id);
        requireActive(row);
        return row.getChunkContent();
    }

    private KnowledgeDocumentsDO requireActive(InterviewKnowledgeDO row) {
        if (row != null && row.getDocumentId() != null && row.getEmbeddingStatus() == EmbeddingStatusEnum.READY) {
            KnowledgeDocumentsDO doc = documents.selectById(row.getDocumentId());
            if (doc != null && doc.getIsActive() && !doc.getIsDeleted()) {
                return doc;
            }
        }
        throw new ClientException("切片对应版本已失效，请刷新后重试");
    }

    /**
     * 录入按岗位和一级分类分组，修订只允许基于原文档的当前版本。
     */
    @Override
    public synchronized String save(Long id, KnowledgeChunkReqDTO request) {
        String category = request.getCategory().strip();
        String sub = request.getSubCategory().strip();
        String title = request.getTitle().strip();
        String content = request.getContent();
        validate(category, sub, title, content);
        InterviewKnowledgeDO original = id == null ? null : chunks.selectById(id);
        KnowledgeDocumentsDO source = id == null ? null : requireActive(original);
        String name = source == null ? MANUAL_PREFIX + request.getJobDirection().getDesc() + "-" + category + ".md"
                : source.getDocumentName();
        if (source == null && (category.contains("/") || category.contains("\\"))) {
            throw new ClientException("手动录入的分类不能包含路径分隔符");
        }
        if (name.length() > 255) {
            throw new ClientException("一级分类过长，请缩短后重试");
        }
        KnowledgeDocumentsDO latest = documents.selectOne(Wrappers.<KnowledgeDocumentsDO>lambdaQuery()
                .eq(KnowledgeDocumentsDO::getDocumentName, name)
                .orderByDesc(KnowledgeDocumentsDO::getVersion).last("LIMIT 1"));
        long versionId = IdWorker.getId();
        long group = latest == null ? versionId : latest.getDocumentGroupId();
        if (tasks.busy(group)) {
            throw new ClientException("此文档正在导入，请等任务完成后再修改");
        }
        if (id == null && latest != null) {
            if (!"MANUAL".equals(latest.getChunkStrategy())) {
                throw new ClientException("手动文档名称已被占用，请更换分类");
            }
            Long activeId = documents.activeId(group);
            if (activeId == null && documents.selectCount(Wrappers.<KnowledgeDocumentsDO>lambdaQuery()
                    .eq(KnowledgeDocumentsDO::getDocumentGroupId, group)
                    .eq(KnowledgeDocumentsDO::getStatus, KnowledgeDocumentStatusEnum.READY)) > 0) {
                throw new ClientException("该手动文档已停用，请先在文档管理中恢复并启用原版本");
            }
            source = activeId == null ? null : documents.selectById(activeId);
        }
        if (source != null && (source.getJobDirection() != request.getJobDirection()
                || !source.getCategory().equals(category))) {
            throw new ClientException("无法通过切片修改文档的岗位或一级分类");
        }
        boolean manual = source == null || "MANUAL".equals(source.getChunkStrategy());
        List<InterviewKnowledgeDO> rows = revisedRows(source, original, request, versionId);
        int index = original == null ? rows.size() - 1 : original.getChunkIndex();
        byte[] bytes = manual ? render(rows) : storage.read(source.getFilePath());
        String fileHash = KnowledgeVersionWriter.digest(bytes);
        if (!manual && !Objects.equals(source.getFileHash(), fileHash)) {
            throw new ClientException("原文摘要不一致，无法保存切片");
        }
        Map<String, Object> options = revisionConfig(source, rows, index, manual);
        KnowledgeDocumentsDO doc = KnowledgeDocumentsDO.builder().documentId(versionId).documentGroupId(group)
                .documentName(name).version(latest == null ? 1 : latest.getVersion() + 1)
                .filePath("documents/" + group + "/" + versionId + ".md").fileSize((long) bytes.length)
                .fileType("md").fileHash(fileHash).category(category).jobDirection(request.getJobDirection())
                .chunkStrategy(manual ? "MANUAL" : source.getChunkStrategy()).chunkConfig(options)
                .chunkCount(rows.size()).embeddingModel(model).isActive(false).isDeleted(false)
                .status(KnowledgeDocumentStatusEnum.DRAFT).build();
        writer.persist(doc, rows, bytes, true);
        return Long.toString(versionId);
    }

    /**
     * 使用新主键构造版本快照，历史记录和向量均不就地修改。
     */
    private List<InterviewKnowledgeDO> revisedRows(KnowledgeDocumentsDO source, InterviewKnowledgeDO original,
                                                    KnowledgeChunkReqDTO request, long versionId) {
        String category = request.getCategory().strip();
        String sub = request.getSubCategory().strip();
        String title = request.getTitle().strip();
        String content = request.getContent();
        List<InterviewKnowledgeDO> rows = source == null ? new ArrayList<>()
                : new ArrayList<>(chunks.selectList(Wrappers.<InterviewKnowledgeDO>lambdaQuery()
                        .eq(InterviewKnowledgeDO::getDocumentId, source.getDocumentId())
                        .orderByAsc(InterviewKnowledgeDO::getChunkIndex)));
        String hash = KnowledgeVersionWriter.chunkHash(sub, title, content);
        if (rows.stream().anyMatch(row -> row.getChunkHash().equals(hash))) {
            throw new ClientException("该内容与已有切片相同，无需重复提交");
        }
        int index = original == null ? rows.size() : original.getChunkIndex();
        InterviewKnowledgeDO changed = InterviewKnowledgeDO.builder().category(category).subCategory(sub)
                .chunkTitle(title).chunkContent(content).chunkHash(hash)
                .characterCount(content.codePointCount(0, content.length())).build();
        if (original == null) {
            rows.add(changed);
        } else {
            rows.set(index, changed);
        }
        for (int i = 0; i < rows.size(); i++) {
            InterviewKnowledgeDO row = rows.get(i);
            row.setDocumentId(versionId);
            row.setKnowledgeId(null);
            row.setChunkIndex(i);
            row.setCreateTime(null);
            row.setUpdateTime(null);
            row.setEmbeddingStatus(EmbeddingStatusEnum.PENDING);
            row.setErrorMessage(null);
        }
        return rows;
    }

    /**
     * 记录手改切片序号和基准版本，供重导提示及提交时核对。
     */
    private Map<String, Object> revisionConfig(KnowledgeDocumentsDO source, List<InterviewKnowledgeDO> rows,
                                               int index, boolean manual) {
        Map<String, Object> options = source == null ? new HashMap<>() : new HashMap<>(source.getChunkConfig());
        options.put("baseVersion", source == null ? null : source.getDocumentId().toString());
        options.put("selection", KnowledgeVersionWriter.selection(rows));
        if (!manual) {
            List<Integer> edited = new ArrayList<>();
            if (options.get("edited") instanceof List<?> previous) {
                previous.forEach(value -> edited.add(((Number) value).intValue()));
            }
            if (!edited.contains(index)) {
                edited.add(index);
            }
            options.put("edited", edited);
        }
        return options;
    }

    /**
     * 与导入线程使用相同的输入预算，避免生成无法处理的单题。
     */
    private void validate(String category, String sub, String title, String content) {
        if ((category + sub + title).codePoints()
                .anyMatch(Character::isISOControl)) {
            throw new ClientException("分类或标题格式不正确");
        }
        reader.decode(content.getBytes(StandardCharsets.UTF_8), "切片正文");
        if ((sub + "\n" + title + "\n" + content).getBytes(StandardCharsets.UTF_8).length + 2 > config.getTokenBudget()) {
            throw new ClientException("题目超出单次向量输入预算，请缩短后提交");
        }
    }

    /**
     * 系统维护的手动文档以每次发布的题目快照作为 Markdown 原文。
     */
    private byte[] render(List<InterviewKnowledgeDO> rows) {
        StringBuilder markdown = new StringBuilder();
        for (InterviewKnowledgeDO row : rows) {
            markdown.append("# ").append(row.getSubCategory().isBlank() ? "未分类" : row.getSubCategory())
                    .append("\n\n## ").append(row.getChunkTitle()).append("\n\n")
                    .append(row.getChunkContent()).append("\n\n");
        }
        byte[] bytes = markdown.toString().getBytes(StandardCharsets.UTF_8);
        if (bytes.length > KnowledgeMarkdownReader.FILE_LIMIT) {
            throw new ClientException("手动录入文档已超过 10 MiB，请使用其他分类");
        }
        return bytes;
    }
}
