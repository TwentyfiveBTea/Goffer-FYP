package com.mi.goffer.common.util;

import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * @Author: TwentyFiveBTea
 * @Date: 2026/4/1 14:39
 * @Description: 按 Markdown 标题和段落切分知识文档
 */
@Component
public class MarkdownChunkParser {

    public static final int SIZE = 1500;
    public static final int OVERLAP = 150;
    public static final int MINIMUM = 10;
    private static final Pattern HEADING = Pattern.compile("^ {0,3}(#{1,2})[ \\t]+(.+)$");
    private static final Pattern FENCE = Pattern.compile("^ {0,3}(```+|~~~+)(.*)$");
    private static final Pattern FONT = Pattern.compile("(?i)</?font(?:\\s[^>]*)?>");

    /**
     * 问题序号为零表示无二级标题，改用段落切分。
     */
    @Getter
    @AllArgsConstructor
    @EqualsAndHashCode
    public static class Chunk {

        /**
         * 问题序号，段落切分时为零
         */
        private final int question;

        /**
         * 知识子分类
         */
        private final String subCategory;

        /**
         * 切片标题
         */
        private final String title;

        /**
         * 切片正文
         */
        private final String content;
    }

    /**
     * 保留原有缩进与换行，仅清理题库标题中的旧字体标记。
     */
    public List<Chunk> parse(String markdown) {
        List<Chunk> chunks = new ArrayList<>();
        String subCategory = "";
        String title = "";
        int question = 0;
        String fence = null;
        StringBuilder body = new StringBuilder();
        List<int[]> codeRanges = new ArrayList<>();
        int codeStart = 0;
        var lines = markdown.lines().iterator();
        while (lines.hasNext()) {
            String line = lines.next();
            Matcher marker = FENCE.matcher(line);
            Matcher heading = HEADING.matcher(line);
            if (fence == null && heading.matches()) {
                split(chunks, subCategory, title, question, body.toString(), codeRanges);
                body.setLength(0);
                codeRanges.clear();
                String text = FONT.matcher(heading.group(2)).replaceAll("").strip();
                if (heading.group(1).length() == 1) {
                    subCategory = text;
                    title = "";
                } else {
                    title = text;
                    question++;
                }
                continue;
            }
            if (marker.matches()) {
                if (fence == null) {
                    fence = marker.group(1);
                    codeStart = body.length();
                } else if (marker.group(1).startsWith(fence) && marker.group(2).isBlank()) {
                    codeRanges.add(new int[]{codeStart, body.length() + line.length()});
                    fence = null;
                }
            }
            body.append(line).append('\n');
        }
        if (fence != null) {
            codeRanges.add(new int[]{codeStart, body.length()});
        }
        split(chunks, subCategory, title, question, body.toString(), codeRanges);
        return chunks;
    }

    /**
     * 优先按空行断开，超长代码块独立保留。重叠区不截断代码或 Unicode 代理对。
     */
    private void split(List<Chunk> chunks, String subCategory, String title, int question,
                       String body, List<int[]> ranges) {
        int start = 0;
        int range = 0;
        int length = body.stripTrailing().length();
        while (start < length) {
            int end = Math.min(start + SIZE, length);
            if (end < length) {
                int paragraph = start + body.substring(start, end).lastIndexOf("\n\n");
                if (paragraph > start + SIZE / 2) {
                    end = paragraph + 1;
                }
                if (Character.isLowSurrogate(body.charAt(end))) {
                    end--;
                }
            }
            while (range < ranges.size() && ranges.get(range)[1] <= end) {
                range++;
            }
            if (range < ranges.size() && ranges.get(range)[0] < end) {
                int[] code = ranges.get(range);
                if (code[0] > start) {
                    end = code[0];
                } else {
                    end = code[1];
                    range++;
                }
            }
            String content = body.substring(start, end).stripTrailing();
            if (!content.isBlank() && (title.length() + content.length() >= MINIMUM || end < length)) {
                String label = title.isBlank() ? "段落 " + (chunks.size() + 1) : title;
                chunks.add(new Chunk(title.isBlank() ? 0 : question, subCategory, label, content));
            }
            if (end >= length) {
                break;
            }
            int next = end - start > OVERLAP * 2 ? end - OVERLAP : end;
            if (range > 0 && ranges.get(range - 1)[1] > next) {
                next = end;
            }
            if (range < ranges.size() && end == ranges.get(range)[0]) {
                next = end;
            }
            start = Character.isLowSurrogate(body.charAt(next)) ? next + 1 : next;
        }
    }
}
