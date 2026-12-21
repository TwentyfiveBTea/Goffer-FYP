package com.mi.goffer.service.impl;

import com.mi.goffer.common.convention.exception.ClientException;
import com.mi.goffer.common.util.KnowledgeStorage;
import com.mi.goffer.dao.entity.InterviewKnowledgeDO;
import com.mi.goffer.dao.entity.KnowledgeDocumentsDO;
import com.mi.goffer.dao.mapper.InterviewKnowledgeMapper;
import com.mi.goffer.dao.mapper.KnowledgeDocumentsMapper;
import com.mi.goffer.dao.mapper.KnowledgeImportTasksMapper;
import com.mi.goffer.service.KnowledgeImportService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/21
 * @Description: 文档与切片版本统一写入，管理对象存储补偿及自动导入事务
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class KnowledgeVersionWriter {

    private final KnowledgeDocumentsMapper documents;
    private final InterviewKnowledgeMapper chunks;
    private final KnowledgeImportTasksMapper tasks;
    private final KnowledgeImportService imports;
    private final KnowledgeStorage storage;
    private final TransactionTemplate transaction;

    /**
     * 单题变更在对象上传完成后再次核对源版本，防止旧页面覆盖其他管理员的修改。
     */
    public void persist(KnowledgeDocumentsDO doc, List<InterviewKnowledgeDO> rows, byte[] bytes, boolean submit) {
        storage.put(doc.getFilePath(), bytes);
        try {
            transaction.executeWithoutResult(status -> {
                tasks.lockQueue();
                if (submit) {
                    Long active = documents.activeId(doc.getDocumentGroupId());
                    if (!Objects.equals(Objects.toString(active, null), doc.getChunkConfig().get("baseVersion"))) {
                        throw new ClientException("生效版本已改变，请刷新后重试");
                    }
                    if (documents.latestVersion(doc.getDocumentName()) + 1 != doc.getVersion()) {
                        throw new ClientException("文档已有新版本，请刷新后重试");
                    }
                }
                documents.insert(doc);
                chunks.insert(rows, 200);
                if (submit) {
                    imports.submit(doc.getDocumentId());
                }
            });
        } catch (RuntimeException ex) {
            try {
                storage.discard(doc.getFilePath());
            } catch (RuntimeException cleanup) {
                log.error("文档版本对象清理失败，文档编号 {}", doc.getDocumentId(), cleanup);
            }
            throw ex;
        }
    }

    /**
     * 统一版本选择摘要，避免重导时遗漏正文编辑。
     */
    static String selection(List<InterviewKnowledgeDO> rows) {
        String text = rows.stream().map(InterviewKnowledgeDO::getChunkHash).collect(Collectors.joining());
        return digest(text.getBytes(StandardCharsets.UTF_8));
    }

    static String chunkHash(String subCategory, String title, String content) {
        return digest((subCategory + "\0" + title + "\0" + content).getBytes(StandardCharsets.UTF_8));
    }

    static String digest(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
