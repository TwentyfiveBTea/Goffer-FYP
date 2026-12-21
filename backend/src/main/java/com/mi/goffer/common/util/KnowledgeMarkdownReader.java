package com.mi.goffer.common.util;

import com.mi.goffer.common.convention.exception.ClientException;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/20
 * @Description: Markdown 文件边界及严格 UTF-8 文本校验
 */
@Component
public class KnowledgeMarkdownReader {

    public static final int FILE_LIMIT = 10 * 1024 * 1024;

    /**
     * 在加载文件内容前校验整批字节数与文件数量。
     */
    public void validateBatch(List<MultipartFile> files) {
        if (files.isEmpty() || files.size() > 20) {
            throw new ClientException("请每次选择 1 至 20 份文档");
        }
        if (files.stream().mapToLong(MultipartFile::getSize).sum() > 50L * 1024 * 1024) {
            throw new ClientException("每批文档合计不能超过 50 MiB");
        }
    }

    /**
     * 拒绝路径、空文件名及非 Markdown 扩展名。
     */
    public String name(MultipartFile file) {
        String name = file.getOriginalFilename();
        if (name == null || name.length() > 255 || !name.toLowerCase(Locale.ROOT).endsWith(".md")
                || name.contains("/") || name.contains("\\") || name.codePoints().anyMatch(Character::isISOControl)
                || name.substring(0, name.length() - 3).isBlank()) {
            throw new ClientException("请选择文件名有效且不超过 255 字符的 .md 文档");
        }
        return name;
    }

    /**
     * 保留上传原始字节，确保摘要和对象内容一致。
     */
    public byte[] read(MultipartFile file) {
        if (file.isEmpty() || file.getSize() > FILE_LIMIT) {
            throw new ClientException(name(file) + " 不能为空或超过 10 MiB");
        }
        try {
            return file.getBytes();
        } catch (IOException ex) {
            throw new ClientException("读取上传文件失败", ex);
        }
    }

    /**
     * 只在解析视图移除 UTF-8 BOM，禁止替换非法字节或静默丢弃二进制内容。
     */
    public String decode(byte[] bytes, String name) {
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException ex) {
            throw new ClientException(name + " 不是有效的 UTF-8 文档");
        }
        if (text.startsWith("\uFEFF")) {
            text = text.substring(1);
        }
        if (text.isBlank() || text.startsWith("%PDF-") || text.startsWith("GIF89a") || text.startsWith("GIF87a")
                || text.codePoints().anyMatch(c -> Character.isISOControl(c) && c != '\t' && c != '\n' && c != '\r')) {
            throw new ClientException(name + " 内容为空或包含二进制数据");
        }
        return text;
    }
}
