package com.mi.goffer.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.mi.goffer.common.enums.JobDirectionEnum;
import com.mi.goffer.common.enums.MessageRoleEnum;
import com.mi.goffer.common.prompt.ChatPrompt;
import com.mi.goffer.dao.entity.MessagesDO;
import com.mi.goffer.dao.entity.SessionsDO;
import com.mi.goffer.dto.req.KnowledgeSearchReqDTO;
import com.mi.goffer.dto.resp.KnowledgeHitRespDTO;
import com.mi.goffer.service.KnowledgeSearchService;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/21
 * @Description: 文字和语音面试的单轮目标、上下文及知识参考组装
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InterviewMessageBuilder {

    private static final Pattern REVIEW = Pattern.compile("(请|麻烦)?(结束(本次|这次)?面试|开始复盘|进入复盘|面试结束|总结本次面试)[。！!？?]*");
    private static final Pattern GREETING = Pattern.compile(
            "^(?:你好[，,]\\s*我是\\s*Goffer[，,]\\s*)?如果你准备好了我们随时开始面试[。.!！]?");

    static String questionText(String content) {
        return GREETING.matcher(content.strip()).replaceFirst("").strip();
    }

    static boolean requestsReview(String message) {
        return message != null && REVIEW.matcher(message.strip()).matches();
    }

    private final KnowledgeSearchService searchService;
    private final ObjectMapper mapper;

    /**
     * 历史已包含本轮候选人消息。把本轮数据封装为一条用户消息，避免重复发送或提升到系统角色。
     */
    public List<ChatMessage> build(SessionsDO session, List<MessagesDO> history, String answer, boolean voice) {
        int mode = session.getMode();
        boolean hasAnswer = answer != null && !answer.isBlank();
        boolean review = Integer.valueOf(1).equals(session.getStatus()) || requestsReview(answer);
        String prompt = voice ? ChatPrompt.getVoiceSystemPrompt(mode) : ChatPrompt.getSystemPrompt(mode);
        String goal = hasAnswer ? "根据进度出题、追问或复盘" : "开场问候";
        if (review) {
            goal = "复盘，不再提问";
        }
        List<ChatMessage> messages = new ArrayList<>();
        messages.add(SystemMessage.from(prompt + "\n本轮目标：" + goal));
        String previous = "";
        for (int i = 0; i < history.size(); i++) {
            MessagesDO row = history.get(i);
            if (MessageRoleEnum.CANDIDATE.getCode().equals(row.getRole())) {
                if (i == history.size() - 1 && hasAnswer && answer.equals(row.getContent())) {
                    continue;
                }
                messages.add(UserMessage.from(mapper.createObjectNode().put("answer", row.getContent()).toString()));
            } else if (MessageRoleEnum.INTERVIEWER.getCode().equals(row.getRole())) {
                previous = row.getContent();
                messages.add(AiMessage.from(previous));
            }
        }
        ObjectNode data = mapper.createObjectNode().put("answer", hasAnswer ? answer : "");
        if (session.getLastCompress() != null) {
            data.put("historySummary", session.getLastCompress());
        }
        var references = data.putArray("references");
        if (!review && hasAnswer && (mode == 1 || mode == 2)) {
            for (KnowledgeHitRespDTO hit : references(mode, previous, answer)) {
                references.addObject().put("title", limit(hit.getTitle(), 160)).put("content", hit.getContent());
            }
        }
        messages.add(UserMessage.from(data.toString()));
        return messages;
    }

    /**
     * 结合上一题检索简短回答。仅截取检索输入，不裁剪交给面试官的原回答。
     */
    private List<KnowledgeHitRespDTO> references(int mode, String previous, String answer) {
        JobDirectionEnum job = mode == 1 ? JobDirectionEnum.BACKEND : JobDirectionEnum.FRONTEND;
        KnowledgeSearchReqDTO request = new KnowledgeSearchReqDTO();
        request.setJobDirection(job);
        String question = questionText(previous);
        String topic = question.isBlank()
                ? (mode == 1 ? "Java 并发 MySQL Redis" : "Vue JavaScript CSS") : question;
        request.setQuery(limit(topic, 512) + "\n" + limit(answer.strip(), 1535));
        try {
            return searchService.search(request).getItems();
        } catch (RuntimeException ex) {
            log.warn("本轮面试跳过知识参考，岗位 {}，异常类型 {}", job, ex.getClass().getSimpleName());
            return List.of();
        }
    }

    private String limit(String text, int max) {
        if (text.length() <= max) {
            return text;
        }
        return text.substring(0, Character.isHighSurrogate(text.charAt(max - 1)) ? max - 1 : max);
    }
}
