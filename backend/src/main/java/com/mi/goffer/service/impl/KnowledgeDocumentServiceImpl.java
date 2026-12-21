package com.mi.goffer.service.impl;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.mi.goffer.common.convention.exception.ClientException;
import com.mi.goffer.common.enums.EmbeddingStatusEnum;
import com.mi.goffer.common.enums.KnowledgeDocumentStatusEnum;
import com.mi.goffer.common.util.KnowledgeMarkdownReader;
import com.mi.goffer.common.util.KnowledgeStorage;
import com.mi.goffer.common.util.MarkdownChunkParser;
import com.mi.goffer.common.util.MarkdownChunkParser.Chunk;
import com.mi.goffer.dao.entity.InterviewKnowledgeDO;
import com.mi.goffer.dao.entity.KnowledgeDocumentsDO;
import com.mi.goffer.dao.mapper.InterviewKnowledgeMapper;
import com.mi.goffer.dao.mapper.KnowledgeDocumentsMapper;
import com.mi.goffer.dto.req.KnowledgeDraftReqDTO;
import com.mi.goffer.dto.resp.KnowledgeDocumentRespDTO;
import com.mi.goffer.dto.resp.KnowledgeDraftRespDTO;
import com.mi.goffer.dto.resp.KnowledgePreviewRespDTO;
import com.mi.goffer.service.KnowledgeDocumentService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/20
 * @Description: 知识文档预览、版本判重和草稿持久化
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KnowledgeDocumentServiceImpl implements KnowledgeDocumentService {

    private final KnowledgeDocumentsMapper documents;
    private final InterviewKnowledgeMapper knowledge;
    private final KnowledgeMarkdownReader reader;
    private final MarkdownChunkParser parser;
    private final KnowledgeStorage storage;
    private final TransactionTemplate transaction;

    @Value("${langchain4j.open-ai.embedding-model.model-name}")
    private String embeddingModel;

    /**
     * 预览无需访问存储或模型，按上传顺序返回结果。
     */
    @Override
    public List<KnowledgePreviewRespDTO> preview(List<MultipartFile> files) {
        reader.validateBatch(files);
        return files.stream().map(file -> {
            String name = reader.name(file);
            String markdown = reader.decode(reader.read(file), name);
            return new KnowledgePreviewRespDTO(name, name.substring(0, name.length() - 3).strip(),
                    parser.parse(markdown), null);
        }).toList();
    }

    /**
     * 单机串行分配同名文档版本，远端对象写入不占用数据库事务。
     */
    @Override
    public synchronized KnowledgeDraftRespDTO save(MultipartFile file, KnowledgeDraftReqDTO request) {
        String name = reader.name(file);
        byte[] bytes = reader.read(file);
        String hash = digest(bytes);
        List<Chunk> chunks = parser.parse(reader.decode(bytes, name));
        String category = request.getCategory().strip();
        long id = IdWorker.getId();
        List<InterviewKnowledgeDO> rows = prepare(chunks, request, id, category);
        String selection = rows.stream().map(InterviewKnowledgeDO::getChunkHash).collect(Collectors.joining());
        Map<String, Object> config = Map.of("size", MarkdownChunkParser.SIZE, "overlap", MarkdownChunkParser.OVERLAP,
                "minimum", MarkdownChunkParser.MINIMUM, "selection", digest(selection.getBytes(StandardCharsets.UTF_8)));

        KnowledgeDocumentsDO doc = KnowledgeDocumentsDO.builder()
                .documentId(id).documentName(name).fileType("md").fileSize((long) bytes.length).fileHash(hash)
                .category(category).jobDirection(request.getJobDirection()).chunkStrategy("MARKDOWN")
                .chunkConfig(config).chunkCount(rows.size()).embeddingModel(embeddingModel)
                .status(KnowledgeDocumentStatusEnum.DRAFT).isActive(false).isDeleted(false).build();
        KnowledgeDraftRespDTO conflict = resolveVersion(doc, request.getConfirmation());
        if (conflict != null) {
            return conflict;
        }
        persist(doc, rows, bytes);
        return new KnowledgeDraftRespDTO("已保存草稿 v" + doc.getVersion(), null, Long.toString(id));
    }

    /**
     * 比较同名版本与异名重复内容，确认后再次校验最新版本号。
     */
    private KnowledgeDraftRespDTO resolveVersion(KnowledgeDocumentsDO doc, String confirmed) {
        String name = doc.getDocumentName();
        String hash = doc.getFileHash();
        List<KnowledgeDocumentsDO> matches = documents.selectList(Wrappers.<KnowledgeDocumentsDO>lambdaQuery()
                .and(q -> q.eq(KnowledgeDocumentsDO::getDocumentName, name).or().eq(KnowledgeDocumentsDO::getFileHash, hash))
                .orderByDesc(KnowledgeDocumentsDO::getVersion, KnowledgeDocumentsDO::getDocumentId));
        KnowledgeDocumentsDO latest = null;
        KnowledgeDocumentsDO duplicate = null;
        for (KnowledgeDocumentsDO item : matches) {
            if (name.equals(item.getDocumentName())) {
                if (latest == null) {
                    latest = item;
                }
                if (!item.getIsDeleted() && hash.equals(item.getFileHash()) && doc.getCategory().equals(item.getCategory())
                        && item.getJobDirection() == doc.getJobDirection()
                        && doc.getChunkStrategy().equals(item.getChunkStrategy())
                        && doc.getChunkConfig().equals(item.getChunkConfig())
                        && embeddingModel.equals(item.getEmbeddingModel())) {
                    return new KnowledgeDraftRespDTO("相同内容与配置已存在，已跳过", null, item.getDocumentId().toString());
                }
            } else if (!item.getIsDeleted()) {
                duplicate = item;
            }
        }
        String confirmation = (latest == null ? "" : latest.getDocumentId()) + ":"
                + (duplicate == null ? "" : duplicate.getDocumentId());
        if ((latest != null || duplicate != null) && !confirmation.equals(confirmed)) {
            String message = duplicate == null ? "" : "内容与《" + duplicate.getDocumentName() + "》相同。";
            message += latest == null ? "仍要保存为独立文档吗？" : "同名文档已存在，确认创建新版本吗？";
            return new KnowledgeDraftRespDTO(message, confirmation, null);
        }

        long groupId = latest == null ? doc.getDocumentId() : latest.getDocumentGroupId();
        doc.setDocumentGroupId(groupId);
        doc.setVersion(latest == null ? 1 : latest.getVersion() + 1);
        doc.setFilePath("documents/" + groupId + "/" + doc.getDocumentId() + ".md");
        return null;
    }

    /**
     * 原文写入后再开启短事务，切片与版本元数据共同提交。
     */
    private void persist(KnowledgeDocumentsDO doc, List<InterviewKnowledgeDO> rows, byte[] bytes) {
        storage.put(doc.getFilePath(), bytes);
        try {
            transaction.executeWithoutResult(status -> {
                documents.insert(doc);
                knowledge.insert(rows, 200);
            });
        } catch (RuntimeException ex) {
            try {
                storage.discard(doc.getFilePath());
            } catch (RuntimeException cleanup) {
                log.error("知识草稿对象清理失败，文档编号 {}", doc.getDocumentId(), cleanup);
            }
            throw ex;
        }
    }

    /**
     * 基于服务端重新解析的切片应用修改，排除项不占用最终序号。
     */
    private List<InterviewKnowledgeDO> prepare(List<Chunk> chunks, KnowledgeDraftReqDTO request,
                                               long id, String category) {
        Set<Integer> changed = new HashSet<>(request.getExcluded());
        changed.addAll(request.getEdits().keySet());
        if (changed.stream().anyMatch(i -> i == null || i < 0 || i >= chunks.size())) {
            throw new ClientException("切片序号无效，请重新预览");
        }
        List<InterviewKnowledgeDO> rows = new ArrayList<>();
        long editSize = 0;
        for (int i = 0; i < chunks.size(); i++) {
            if (request.getExcluded().contains(i)) {
                continue;
            }
            Chunk chunk = chunks.get(i);
            String content = request.getEdits().getOrDefault(i, chunk.getContent());
            if (request.getEdits().containsKey(i)) {
                byte[] edited = content.getBytes(StandardCharsets.UTF_8);
                editSize += edited.length;
                if (editSize > KnowledgeMarkdownReader.FILE_LIMIT) {
                    throw new ClientException("修改的切片合计不能超过 10 MiB");
                }
                reader.decode(edited, "切片");
            }
            if (chunk.getSubCategory().length() > 255) {
                throw new ClientException("一级标题长度不能超过 255 字符");
            }
            String input = chunk.getSubCategory() + "\0" + chunk.getTitle() + "\0" + content;
            rows.add(InterviewKnowledgeDO.builder()
                    .documentId(id).category(category).subCategory(chunk.getSubCategory())
                    .chunkIndex(rows.size()).chunkTitle(chunk.getTitle()).chunkContent(content)
                    .chunkHash(digest(input.getBytes(StandardCharsets.UTF_8)))
                    .characterCount(content.codePointCount(0, content.length()))
                    .embeddingStatus(EmbeddingStatusEnum.PENDING).build());
        }
        if (rows.isEmpty()) {
            throw new ClientException("请至少保留一个有效切片");
        }
        return rows;
    }

    /**
     * 对原文及最终切片分别生成稳定摘要。
     */
    private String digest(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    /**
     * 列表不暴露对象键及原文。
     */
    @Override
    public List<KnowledgeDocumentRespDTO> list() {
        return documents.selectList(Wrappers.<KnowledgeDocumentsDO>lambdaQuery()
                .eq(KnowledgeDocumentsDO::getIsDeleted, false)
                .orderByDesc(KnowledgeDocumentsDO::getCreateTime, KnowledgeDocumentsDO::getDocumentId))
                .stream().map(doc -> new KnowledgeDocumentRespDTO(doc.getDocumentId().toString(),
                        doc.getDocumentName(), doc.getVersion(), doc.getCategory(), doc.getJobDirection(),
                        doc.getChunkCount(), doc.getFileSize(), doc.getStatus(), doc.getCreateTime(), doc.getIsActive())).toList();
    }

    /**
     * 读取原始版本与实际保存的切片，避免重新切分丢失手工修改。
     */
    @Override
    public KnowledgePreviewRespDTO detail(long id) {
        KnowledgeDocumentsDO doc = documents.selectById(id);
        if (doc == null || doc.getIsDeleted()) {
            throw new ClientException("文档不存在或已删除");
        }
        byte[] bytes = storage.read(doc.getFilePath());
        if (!digest(bytes).equals(doc.getFileHash())) {
            throw new ClientException("原文校验失败，请检查对象存储");
        }
        List<Chunk> chunks = knowledge.selectList(Wrappers.<InterviewKnowledgeDO>lambdaQuery()
                        .eq(InterviewKnowledgeDO::getDocumentId, id).orderByAsc(InterviewKnowledgeDO::getChunkIndex))
                .stream().map(row -> new Chunk(0, row.getSubCategory(), row.getChunkTitle(), row.getChunkContent()))
                .toList();
        return new KnowledgePreviewRespDTO(doc.getDocumentName(), doc.getCategory(), chunks,
                reader.decode(bytes, doc.getDocumentName()));
    }
}
