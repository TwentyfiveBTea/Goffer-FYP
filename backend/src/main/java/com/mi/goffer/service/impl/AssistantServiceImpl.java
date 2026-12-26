package com.mi.goffer.service.impl;

import com.baomidou.mybatisplus.core.toolkit.StringUtils;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mi.goffer.common.convention.exception.ClientException;
import com.mi.goffer.common.enums.MessageRoleEnum;
import com.mi.goffer.common.prompt.ChatPrompt;
import com.mi.goffer.dao.entity.MessagesDO;
import com.mi.goffer.dao.entity.ScoresDO;
import com.mi.goffer.dao.entity.SessionsDO;
import com.mi.goffer.dao.mapper.MessagesMapper;
import com.mi.goffer.dao.mapper.ScoresMapper;
import com.mi.goffer.dao.mapper.SessionsMapper;
import com.mi.goffer.dto.req.ChatReqDTO;
import com.mi.goffer.dto.req.InterviewReqDTO;
import com.mi.goffer.dto.resp.*;
import com.mi.goffer.service.AssistantService;
import com.mi.goffer.service.VoiceService;
import com.mi.goffer.service.impl.hardware.InterviewMonitor;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.chat.response.StreamingChatResponseHandler;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;
import reactor.core.publisher.Flux;

import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static com.mi.goffer.common.constant.ChatConstant.*;
import static com.mi.goffer.common.convention.errorcode.BaseErrorCode.*;

/**
 * @Author: TwentyFiveBTea
 * @Date: 2026/3/23 17:21
 * @Description: 大模型服务层实现类
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class AssistantServiceImpl implements AssistantService {

    private static final String INVALID_SCORE = "\n\n评分数据不完整，本次未保存评分，请重新发送“结束面试”。";
    private record TurnKey(String userId, Long sessionId) {}

    private final Set<TurnKey> activeTurns = ConcurrentHashMap.newKeySet();
    private final MessagesMapper messagesMapper;
    private final SessionsMapper sessionsMapper;
    private final ScoresMapper scoresMapper;
    private final InterviewMessageBuilder interviewMessages;
    private final ChatModel chatModel;
    private final StreamingChatModel streamingChatModel;
    private final ConversationContextManager conversationContextManager;
    private final VoiceService voiceService;
    private final InterviewMonitor monitor;
    private final TransactionTemplate transaction;

    // TTS 音频缓存：key = sessionId，value = 缓存的音频数据（无过期时间，前端请求后即删除）
    private final Map<Long, byte[]> ttsAudioCache = new java.util.concurrent.ConcurrentHashMap<>();
//    // 文本流 Sinks 缓存：key = sessionId，value = sink（voiceInterview 写入，interviewTextStream 订阅）
//    private final Map<Long, Sinks.Many<String>> textSinkCache = new java.util.concurrent.ConcurrentHashMap<>();

    // json 匹配正则：只匹配代码块格式，纯文本 JSON 由 removeJsonByBraceMatch 处理
    private static final Pattern JSON_PATTERN = Pattern.compile(
            "```json\\s*\\n?(.*?)\\n?```",
            Pattern.DOTALL
    );

    /**
     * 普通对话
     *
     * @param userId 用户id
     * @return Flux<ChatRespDTO> 流式响应
     */
    @Override
    public Flux<ChatRespDTO> chat(String userId, ChatReqDTO reqDTO) {
        Long sessionId = reqDTO.getSessionId();
        // 首次请求，sessionId 为空，自动创建会话
        if (sessionId == null) {
            SessionsDO newSession = SessionsDO.builder()
                    .userId(userId)
                    .title(DEFAULT_TITLE)
                    .mode(0)
                    .isDeleted(0)
                    .status(-1) // 设置普通会话状态
                    .build();
            sessionsMapper.insert(newSession);
            sessionId = newSession.getSessionId();
            // 异步生成标题
            generateTitleAsync(sessionId, reqDTO.getMessage());
        } else {
            SessionsDO sessionsDO = sessionsMapper.selectById(sessionId);
            if (sessionsDO == null || !userId.equals(sessionsDO.getUserId())
                    || sessionsDO.getIsDeleted() != 0 || sessionsDO.getMode() != 0) {
                throw new ClientException(SESSION_NOT_FOUND);
            }
        }
        final Long finalSessionId = sessionId;
        String message = reqDTO.getMessage();
        SessionsDO sessionsDO = sessionsMapper.selectById(sessionId);
        if (sessionsDO == null) {
            throw new ClientException(SESSION_NOT_FOUND);
        }
        // 持久化用户消息
        messagesMapper.insert(MessagesDO.builder()
                .sessionId(sessionId)
                .role(MessageRoleEnum.USER.getCode())
                .content(message)
                .build());

        List<MessagesDO> uncompressedMessages = conversationContextManager.getUncompressedMessages(sessionId, sessionsDO);
        if (conversationContextManager.needCompress(uncompressedMessages, sessionsDO.getMode())) {
            conversationContextManager.compress(uncompressedMessages, sessionsDO);
            sessionsDO = sessionsMapper.selectById(sessionId);
            uncompressedMessages = conversationContextManager.getUncompressedMessages(sessionId, sessionsDO);
        }

        // 构建聊天消息列表
        List<ChatMessage> messageList = new ArrayList<>();
        // 添加系统提示词
        messageList.add(SystemMessage.from(buildSystemPrompt(sessionsDO)));
        // 添加截断后的消息
        for (MessagesDO truncatedMessage : uncompressedMessages) {
            messageList.add(toChatMessage(truncatedMessage));
        }
        // 未压缩记录已包含当前消息。刚完成压缩时，仍要明确交给模型本轮问题。
        if (uncompressedMessages.isEmpty()) {
            messageList.add(UserMessage.from(message));
        }

        // 流式响应
        StringBuffer fullResponse = new StringBuffer();
        return Flux.create(emitter -> streamingChatModel.chat(messageList, new StreamingChatResponseHandler() {
            @Override
            public void onPartialResponse(String partialResponse) {
                fullResponse.append(partialResponse);
                emitter.next(ChatRespDTO.builder()
                        .sessionId(finalSessionId)
                        .content(partialResponse)
                        .build());
            }

            @Override
            public void onCompleteResponse(ChatResponse completeResponse) {
                if (fullResponse.toString().isBlank()) {
                    emitter.error(new ClientException(MODEL_RESPONSE_FAILED));
                    return;
                }
                messagesMapper.insert(MessagesDO.builder()
                        .sessionId(finalSessionId)
                        .role(MessageRoleEnum.ASSISTANT.getCode())
                        .content(fullResponse.toString())
                        .build()
                );
                emitter.complete();
            }

            @Override
            public void onError(Throwable error) {
                emitter.error(modelFailure(error));
            }
        }));
    }

    private ClientException modelFailure(Throwable failure) {
        log.warn("模型调用失败，异常类型 {}", failure.getClass().getSimpleName());
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof java.net.SocketTimeoutException || cause instanceof java.net.http.HttpTimeoutException
                    || cause instanceof io.netty.handler.timeout.TimeoutException
                    || cause instanceof java.util.concurrent.TimeoutException) {
                return new ClientException(MODEL_TIMEOUT);
            }
        }
        return new ClientException(MODEL_RESPONSE_FAILED);
    }

    // 单进程内，同一会话只能处理一轮输入。同步异常、取消订阅和正常结束都要释放。
    private <T> Flux<T> exclusive(TurnKey id, Supplier<Flux<T>> work) {
        if (!activeTurns.add(id)) {
            throw new ClientException(SESSION_BUSY);
        }
        try {
            return work.get().doFinally(signal -> activeTurns.remove(id));
        } catch (RuntimeException ex) {
            activeTurns.remove(id);
            throw ex;
        }
    }

    /**
     * 面试对话
     *
     * @param userId 用户id
     * @param reqDTO 请求参数
     * @return Flux<InterviewRespDTO> 流式响应
     */
    @Override
    public Flux<InterviewRespDTO> interview(String userId, InterviewReqDTO reqDTO) {
        String message = reqDTO.getMessage();
        if (message != null && !message.isEmpty() && message.isBlank()) {
            throw new ClientException("回答不能为空白字符");
        }
        Long sessionId = reqDTO.getSessionId() == null
                ? createInterviewSession(userId, reqDTO.getMode()) : reqDTO.getSessionId();
        return exclusive(new TurnKey(userId, sessionId), () -> interviewTurn(userId, sessionId, reqDTO.getMode(), message));
    }

    private Flux<InterviewRespDTO> interviewTurn(String userId, Long sessionId, Integer mode, String message) {
        SessionsDO sessionsDO = requireInterview(userId, sessionId, mode);
        final Long finalSessionId = sessionId;
        final Integer currentStatus = sessionsDO.getStatus();
        checkTurn(sessionsDO, message);
        // 持久化用户消息
        if (StringUtils.isNotBlank(message)) {
            MessagesDO userMessage = MessagesDO.builder()
                    .sessionId(sessionId)
                    .role(MessageRoleEnum.CANDIDATE.getCode())
                    .content(message)
                    .build();
            messagesMapper.insert(userMessage);
        }
        // 重新获取会话
        sessionsDO = sessionsMapper.selectById(sessionId);
        // 获取未压缩的消息列表
        List<MessagesDO> uncompressedMessages = conversationContextManager.getUncompressedMessages(sessionId, sessionsDO);
        // 检查是否需要压缩上下文
        if (conversationContextManager.needCompress(uncompressedMessages, sessionsDO.getMode())) {
            conversationContextManager.compress(uncompressedMessages, sessionsDO);
            // 重新加载会话和消息
            sessionsDO = sessionsMapper.selectById(sessionId);
            uncompressedMessages = conversationContextManager.getUncompressedMessages(sessionId, sessionsDO);
        }

        int interviewMode = sessionsDO.getMode();
        List<ChatMessage> messageList = interviewMessages.build(sessionsDO, uncompressedMessages, message, false);
        // 流式响应
        StringBuffer fullResponse = new StringBuffer();
        ScoreBlockFilter scoreFilter = new ScoreBlockFilter();
        return Flux.create(emitter -> streamingChatModel.chat(messageList, new StreamingChatResponseHandler() {
            @Override
            public void onPartialResponse(String partialResponse) {
                fullResponse.append(partialResponse);
                String filtered = scoreFilter.accept(partialResponse);
                if (filtered.length() > 0) {
                    emitter.next(InterviewRespDTO.builder()
                            .sessionId(finalSessionId)
                            .content(filtered)
                            .build());
                }
            }

            @Override
            public void onCompleteResponse(ChatResponse completeResponse) {
                String aiResponse = fullResponse.toString();
                if (aiResponse.isBlank()) {
                    emitter.error(new ClientException(MODEL_RESPONSE_FAILED));
                    return;
                }
                if (!scoreFilter.pending.isEmpty()) {
                    emitter.next(InterviewRespDTO.builder().sessionId(finalSessionId)
                            .content(scoreFilter.pending).build());
                }
                // 持久化 AI 响应
                MessagesDO aiMessageDO = MessagesDO.builder()
                        .sessionId(finalSessionId)
                        .role(MessageRoleEnum.INTERVIEWER.getCode())
                        .content(aiResponse)
                        .build();
                messagesMapper.insert(aiMessageDO);
                // 检测并保存评分（仅在面试进行中状态才处理）
                if (currentStatus == 0 && needsScore(message, aiResponse)
                        && !parseAndSaveScore(userId, interviewMode, finalSessionId, aiResponse)) {
                    emitter.next(InterviewRespDTO.builder().sessionId(finalSessionId).content(INVALID_SCORE).build());
                }
                emitter.complete();
            }

            @Override
            public void onError(Throwable error) {
                emitter.error(modelFailure(error));
            }
        }));
    }

    /**
     * 语音面试
     *
     * @param userId    用户id
     * @param sessionId 会话ID
     * @param mode      面试模式（1：后端面试、2：前端面试）
     * @return Flux<byte[]> 音频流
     */
    @Override
    public Flux<byte[]> voiceInterview(String userId, Long sessionId, Integer mode, MultipartFile audioFile) {
        requireInterview(userId, sessionId, mode);
        final Long finalSessionId = sessionId;
        // ASR: 音频 → 文本
        String transcribedText = voiceService.speechToText(audioFile);

        // 无有效语音输入，返回静音
        if (StringUtils.isBlank(transcribedText)) {
            return Flux.just(voiceService.generateSilence());
        }

        // ASR 有结果，开始 AI → TTS 链路
        StringBuilder aiResponse = new StringBuilder();
//        Sinks.Many<String> sink = Sinks.many().multicast().onBackpressureBuffer();
//        textSinkCache.put(finalSessionId, sink);

        return Flux.create(emitter -> {
            // 调用流式响应，收集完整文本后执行 TTS
            streamInterviewResponseWithCallback(
                    userId,
                    finalSessionId,
                    transcribedText,
                    textChunk -> {
                        aiResponse.append(textChunk);
                    },
                    filteredText -> {

                        // TTS: 文本 → 音频（流式返回）
                        try {
                            Flux<byte[]> ttsFlux = voiceService.textToSpeechStream(filteredText);
                            ttsFlux.subscribe(
                                    emitter::next,
                                    e -> {
                                        log.error("TTS生成失败", e);
                                        emitter.next(voiceService.generateSilence());
                                        emitter.complete();
                                    },
                                    emitter::complete
                            );
                        } catch (Exception e) {
                            log.error("TTS生成异常", e);
                            emitter.next(voiceService.generateSilence());
                            emitter.complete();
                        }
                    },
                    emitter::error
            );
        });
    }

    @Override
    public byte[] voiceInterviewByte(String userId, Long sessionId, Integer mode, MultipartFile audioFile) {
        // 先查 TTS 缓存，有则直接返回（避免重复 LLM 调用）
        byte[] cachedAudio = ttsAudioCache.remove(sessionId);
        if (cachedAudio != null) {
            log.info("voiceInterviewByte - 命中TTS缓存, sessionId: {}, size: {} bytes", sessionId, cachedAudio.length);
            return cachedAudio;
        }

        // 缓存未命中，走原有流程：ASR → LLM → TTS
        Flux<byte[]> audioFlux = voiceInterview(userId, sessionId, mode, audioFile);
        return audioFlux.reduce(new byte[0], (a, b) -> {
            byte[] result = new byte[a.length + b.length];
            System.arraycopy(a, 0, result, 0, a.length);
            System.arraycopy(b, 0, result, a.length, b.length);
            return result;
        }).block(Duration.ofSeconds(60));
    }

    /**
     * 语音面试（合并接口：同时返回音频流和文本流）
     *
     * @param userId    用户id
     * @param sessionId 会话ID
     * @param mode      面试模式（1：后端面试、2：前端面试）
     * @param audioFile 音频文件
     * @return Flux<VoiceInterviewRespDTO> 流式响应（包含音频和文本）
     */
    @Override
    public Flux<VoiceInterviewRespDTO> voiceInterviewWithStream(String userId, Long sessionId, Integer mode, MultipartFile audioFile) {
        requireInterview(userId, sessionId, mode);
        final Long finalSessionId = sessionId;
        // ASR: 音频 → 文本
        String transcribedText = voiceService.speechToText(audioFile);

        // 无有效语音输入，返回静音
        if (StringUtils.isBlank(transcribedText)) {
            byte[] silence = voiceService.generateSilence();
            return Flux.just(VoiceInterviewRespDTO.builder()
                    .sessionId(finalSessionId)
                    .content("")
                    .audioData(silence)
                    .build());
        }

        return Flux.create(emitter -> {
            VoiceInterviewRespDTO userTextDto = VoiceInterviewRespDTO.builder()
                    .sessionId(finalSessionId)
                    .content("user: " + transcribedText)
                    .audioData(null)
                    .build();
            emitter.next(userTextDto);
            StringBuilder aiResponse = new StringBuilder();

            streamInterviewResponseWithCallback(
                    userId,
                    finalSessionId,
                    transcribedText,
                    textChunk -> {
                        aiResponse.append(textChunk);
                        VoiceInterviewRespDTO dto = VoiceInterviewRespDTO.builder()
                                .sessionId(finalSessionId)
                                .content("assistant: " + textChunk)
                                .audioData(null)
                                .build();
                        emitter.next(dto);
                    },
                    filteredText -> {

                        try {
                            Flux<byte[]> ttsFlux = voiceService.textToSpeechStream(filteredText);
                            ttsFlux.subscribe(
                                    audioChunk -> {
                                        VoiceInterviewRespDTO dto = VoiceInterviewRespDTO.builder()
                                                .sessionId(finalSessionId)
                                                .content(null)
                                                .audioData(audioChunk)
                                                .build();
                                        emitter.next(dto);
                                    },
                                    e -> {
                                        log.error("TTS生成失败", e);
                                        emitter.next(VoiceInterviewRespDTO.builder()
                                                .sessionId(finalSessionId)
                                                .content(null)
                                                .audioData(voiceService.generateSilence())
                                                .build());
                                        emitter.complete();
                                    },
                                    emitter::complete
                            );
                        } catch (Exception e) {
                            log.error("TTS生成异常", e);
                            emitter.next(VoiceInterviewRespDTO.builder()
                                    .sessionId(finalSessionId)
                                    .content(null)
                                    .audioData(voiceService.generateSilence())
                                    .build());
                            emitter.complete();
                        }
                    },
                    error -> {
                        log.error("LLM流式响应失败", error);
                        emitter.error(error);
                    }
            );
        });
    }

    /**
     * 带回调的面试流式响应（内部使用）
     *
     * @param userId     用户id
     * @param sessionId  会话id
     * @param message    用户消息
     * @param onPartial  部分响应回调
     * @param onComplete 完成回调，参数为过滤后可供 TTS 使用的文本
     * @param onError    错误回调
     */
    private void streamInterviewResponseWithCallback(
            String userId,
            Long sessionId,
            String message,
            java.util.function.Consumer<String> onPartial,
            java.util.function.Consumer<String> onComplete,
            java.util.function.Consumer<Throwable> onError
    ) {
        SessionsDO sessionsDO = sessionsMapper.selectById(sessionId);
        if (sessionsDO == null) {
            onError.accept(new ClientException(SESSION_NOT_FOUND));
            return;
        }

        checkTurn(sessionsDO, message);
        // 持久化用户消息
        if (StringUtils.isNotBlank(message)) {
            messagesMapper.insert(MessagesDO.builder()
                    .sessionId(sessionId)
                    .role(MessageRoleEnum.CANDIDATE.getCode())
                    .content(message)
                    .build());
        }

        // 上下文压缩检查
        List<MessagesDO> uncompressedMessages = conversationContextManager.getUncompressedMessages(sessionId, sessionsDO);
        if (conversationContextManager.needCompress(uncompressedMessages, sessionsDO.getMode())) {
            conversationContextManager.compress(uncompressedMessages, sessionsDO);
            sessionsDO = sessionsMapper.selectById(sessionId);
            uncompressedMessages = conversationContextManager.getUncompressedMessages(sessionId, sessionsDO);
        }

        int interviewMode = sessionsDO.getMode();
        boolean inProgress = sessionsDO.getStatus() == 0;
        List<ChatMessage> messageList = interviewMessages.build(sessionsDO, uncompressedMessages, message, true);
        // 流式响应
        StringBuffer fullResponse = new StringBuffer();
        ScoreBlockFilter scoreFilter = new ScoreBlockFilter();
        // 行级缓冲：用于流式输出时检测并过滤整行
        final StringBuilder lineBuffer = new StringBuilder();
        final boolean[] isFilteringLine = {false};

        streamingChatModel.chat(messageList, new StreamingChatResponseHandler() {
            @Override
            public void onPartialResponse(String partialResponse) {
                fullResponse.append(partialResponse);
                StringBuilder filtered = new StringBuilder();

                for (char c : scoreFilter.accept(partialResponse).toCharArray()) {
                    if (!isFilteringLine[0]) {
                        lineBuffer.append(c);
                        if (shouldStartFiltering(lineBuffer.toString())) {
                            isFilteringLine[0] = true;
                            filtered.setLength(filtered.lastIndexOf("\n") + 1);
                        } else {
                            filtered.append(c);
                        }
                    }
                    if (c == '\n') {
                        lineBuffer.setLength(0);
                        isFilteringLine[0] = false;
                    }
                }
                if (filtered.length() > 0) {
                    onPartial.accept(filtered.toString());
                }
            }

            @Override
            public void onCompleteResponse(ChatResponse completeResponse) {
                String aiResponse = fullResponse.toString();
                if (aiResponse.isBlank()) {
                    onError.accept(new ClientException(MODEL_RESPONSE_FAILED));
                    return;
                }
                if (!scoreFilter.pending.isEmpty() && !isFilteringLine[0]) {
                    onPartial.accept(scoreFilter.pending);
                }
                // 最终过滤：移除所有引导性文字和评价（兜底处理）
                String filteredForTts = filterInterviewOutput(JSON_PATTERN.matcher(aiResponse).replaceAll(""));
                // 持久化 AI 响应（保留完整内容，包括 JSON）
                messagesMapper.insert(MessagesDO.builder()
                        .sessionId(sessionId)
                        .role(MessageRoleEnum.INTERVIEWER.getCode())
                        .content(aiResponse)
                        .build());
                // 仅在面试复盘阶段（有 JSON 评分数据时）才解析并保存
                if (inProgress && needsScore(message, aiResponse)
                        && !parseAndSaveScore(userId, interviewMode, sessionId, aiResponse)) {
                    onPartial.accept(INVALID_SCORE);
                    filteredForTts += INVALID_SCORE;
                }
                // 通知完成，传递过滤后的文本供 TTS 使用
                onComplete.accept(filteredForTts);
            }

            @Override
            public void onError(Throwable error) {
                onError.accept(modelFailure(error));
            }
        });
    }

    /**
     * 评分块位于回复末尾。跨分片只保留可能属于起始标记的后缀，原始响应仍用于评分入库。
     */
    private static class ScoreBlockFilter {

        private static final String MARKER = "```json";
        private String pending = "";
        private boolean scoring;

        private String accept(String chunk) {
            if (scoring) {
                return "";
            }
            String text = pending + chunk;
            pending = "";
            int start = text.indexOf(MARKER);
            if (start >= 0) {
                scoring = true;
                return text.substring(0, start);
            }
            for (int length = Math.min(text.length(), MARKER.length() - 1); length > 0; length--) {
                if (text.endsWith(MARKER.substring(0, length))) {
                    pending = text.substring(text.length() - length);
                    return text.substring(0, text.length() - length);
                }
            }
            return text;
        }
    }

    /**
     * 判断当前缓冲区是否应该开始过滤
     * 使用贪婪匹配：检测缓冲区结尾是否匹配过滤模式
     *
     * @param currentBuffer 当前行缓冲区内容
     * @return true 表示应该开始过滤该行
     */
    private boolean shouldStartFiltering(String currentBuffer) {
        if (currentBuffer == null || currentBuffer.isEmpty()) {
            return false;
        }
        String trimmed = currentBuffer.trim();

        // 检查各种需要过滤的模式（贪婪匹配）
        // 评价行（直接以评价开头）
        if (trimmed.matches("^评价[：:].*")) {
            return true;
        }
        // 精确追问行
        if (trimmed.matches("^精确追问[：:].*")) {
            return true;
        }
        // 追问引导行
        if (trimmed.matches("^追问点如下.*") || trimmed.matches("^以下是追问.*")) {
            return true;
        }
        // 追问行
        if (trimmed.matches("^追问[：:].*")) {
            return true;
        }
        // 包含分数的行（"xxx分"格式，且行长度合理）
        // 匹配模式：任意内容 + 数字 + 分
        if (trimmed.matches(".*\\d+分.*") && trimmed.length() < 200) {
            return true;
        }
        return false;
    }

    /**
     * 从文本中移除包含 totalScore 的 JSON 对象
     * 通过向前找 {、向后匹配 } 来处理嵌套花括号
     */
    private String removeJsonByBraceMatch(String text) {
        String marker = "totalScore";
        int idx = text.indexOf(marker);
        if (idx == -1) {
            return text;
        }
        // 从 totalScore 位置向前找到起始 {
        int start = idx;
        while (start > 0 && text.charAt(start - 1) != '{') {
            start--;
        }
        if (start == 0) {
            return text;
        }
        // 从 { 开始匹配括号
        int braceCount = 0;
        int end = start;
        while (end < text.length()) {
            char c = text.charAt(end);
            if (c == '{') {
                braceCount++;
            } else if (c == '}') {
                braceCount--;
                if (braceCount == 0) {
                    end++;
                    break;
                }
            }
            end++;
        }
        return text.substring(0, start) + text.substring(end);
    }

    /**
     * 从文本中提取包含 totalScore 的完整 JSON 对象
     */
    private String extractJsonByBraceMatch(String text) {
        String marker = "totalScore";
        int idx = text.indexOf(marker);
        if (idx == -1) {
            return null;
        }
        int start = text.lastIndexOf('{', idx);
        if (start < 0) {
            return null;
        }
        int braceCount = 0;
        int end = start;
        while (end < text.length()) {
            char c = text.charAt(end);
            if (c == '{') {
                braceCount++;
            } else if (c == '}') {
                braceCount--;
                if (braceCount == 0) {
                    end++;
                    break;
                }
            }
            end++;
        }
        String extracted = text.substring(start, end);
        return extracted;
    }

    /**
     * 过滤面试输出中的引导性文字和评价
     * 只保留题目和追问内容，移除"精确追问："、"评价："、"以下是追问"等前缀
     *
     * @param text 原始 AI 输出
     * @return 过滤后的文本
     */
    private String filterInterviewOutput(String text) {
        if (text == null || text.isBlank()) {
            return text;
        }
        // 移除所有以"精确追问："开头的行（整行移除）
        text = text.replaceAll("(?m)^精确追问[：:].*$", "");
        // 移除所有以"评价："开头的行（整行移除）
        text = text.replaceAll("(?m)^评价[：:].*$", "");
        // 移除所有以"以下是追问"开头的行
        text = text.replaceAll("(?m)^以下是追问.*$", "");
        // 移除所有以"追问点如下"开头的行
        text = text.replaceAll("(?m)^追问点如下.*$", "");
        // 移除所有以"追问："开头的行
        text = text.replaceAll("(?m)^追问[：:].*$", "");
        // 移除包含分数的行（如"6分"、"7分"等）
        text = text.replaceAll("(?m)^.*\\d+分.*$", "");
        // 移除纯 JSON 块（用于评分的，从 totalScore 向前找 { 向后匹配 }）
        text = removeJsonByBraceMatch(text);
        // 清理多余的空行
        text = text.replaceAll("\n{3,}", "\n\n");
        return text.trim();
    }

    /**
     * 获取所有会话标题
     *
     * @param userId 用户id
     * @return List<TitleRespDTO> 会话标题列表
     */
    @Override
    public List<TitleRespDTO> getAllChatTitle(String userId) {
        return sessionsMapper.selectList(Wrappers.lambdaQuery(SessionsDO.class)
                        .eq(SessionsDO::getUserId, userId)
                        .eq(SessionsDO::getMode, 0)
                        .eq(SessionsDO::getIsDeleted, 0)
                        .eq(SessionsDO::getStatus, -1)
                        .orderByDesc(SessionsDO::getSessionId))
                .stream().map(sessionsDO -> TitleRespDTO.builder()
                        .sessionId(sessionsDO.getSessionId())
                        .title(sessionsDO.getTitle())
                        .createTime(sessionsDO.getCreateTime())
                        .build())
                .toList();
    }

    /**
     * 查询会话历史
     *
     * @param userId  用户id
     * @param keyword 关键词
     * @return List<QueryChatHistoryRespDTO> 会话历史列表
     * <p>
     * 这里先用模糊查询查询数据库中的 Title，后续如果需要重构，
     * 会考虑将内容持久化到 Elasticsearch 中，
     * 并使用 Elasticsearch 的 Full-Text Search 功能进行查询。
     */
    @Override
    public List<QueryChatHistoryRespDTO> queryChatHistory(String userId, String keyword) {
        return sessionsMapper.selectList(Wrappers.lambdaQuery(SessionsDO.class)
                        .eq(SessionsDO::getUserId, userId)
                        .eq(SessionsDO::getMode, 0)
                        .eq(SessionsDO::getIsDeleted, 0)
                        .eq(SessionsDO::getStatus, -1)
                        .like(SessionsDO::getTitle, keyword)
                        .orderByDesc(SessionsDO::getSessionId))
                .stream().map(sessionsDO -> QueryChatHistoryRespDTO.builder()
                        .sessionId(sessionsDO.getSessionId())
                        .title(sessionsDO.getTitle())
                        .createTime(sessionsDO.getCreateTime())
                        .build())
                .toList();
    }

    /**
     * 获取面试历史信息
     *
     * @param userId 用户id
     * @return List<InterviewHistoryInfoRespDTO> 面试历史信息列表
     */
    @Override
    public List<InterviewHistoryInfoRespDTO> getInterviewHistoryInfo(String userId, Integer mode) {
        if (mode != null && mode != 1 && mode != 2) {
            throw new ClientException(SESSION_MODE_NOT_INTERVIEW);
        }
        List<SessionsDO> sessions = sessionsMapper.selectList(Wrappers.lambdaQuery(SessionsDO.class)
                .eq(SessionsDO::getUserId, userId)
                .in(SessionsDO::getMode, 1, 2)
                .eq(mode != null, SessionsDO::getMode, mode)
                .eq(SessionsDO::getIsDeleted, 0)
                .in(SessionsDO::getStatus, 0, 1)
                .orderByDesc(SessionsDO::getCreateTime));
        List<ScoresDO> scores = scoresMapper.selectList(Wrappers.lambdaQuery(ScoresDO.class)
                .select(ScoresDO::getSessionId, ScoresDO::getScore)
                .eq(ScoresDO::getUserId, userId));
        // sessionId -> ScoresDO
        Map<Long, ScoresDO> scoreMaps = scores.stream()
                .collect(Collectors.toMap(ScoresDO::getSessionId, scoresDO -> scoresDO));

        return sessions.stream()
                .map(session -> {
                    ScoresDO score = scoreMaps.get(session.getSessionId());
                    List<CategoryScoreRespDTO> categoryScores = new ArrayList<>();

                    if (score != null && score.getScore() != null) {
                        categoryScores = score.getScore().entrySet().stream()
                                .map(entry -> CategoryScoreRespDTO.builder()
                                        .category(entry.getKey())
                                        .score(entry.getValue())
                                        .build())
                                .toList();
                    }

                    return InterviewHistoryInfoRespDTO.builder()
                            .sessionId(session.getSessionId())
                            .title(session.getTitle())
                            .mode(session.getMode())
                            .monitorSource(session.getMonitorSource() == null ? null : session.getMonitorSource().getCode())
                            .createTime(session.getCreateTime())
                            .categoryScoreRespDTOList(categoryScores)
                            .build();
                })
                .toList();
    }

    /**
     * 根据会话id获取消息列表
     *
     * @param sessionId 会话id
     * @return List<ChatMessageRespDTO> 消息列表
     */
    @Override
    public List<ChatMessageRespDTO> getMessageBySessionId(String userId, Long sessionId) {
        SessionsDO session = sessionsMapper.selectById(sessionId);
        if (session == null || !userId.equals(session.getUserId()) || session.getIsDeleted() != 0 || session.getMode() != 0) {
            throw new ClientException(SESSION_NOT_FOUND);
        }
        return messagesMapper.selectList(Wrappers.lambdaQuery(MessagesDO.class)
                        .eq(MessagesDO::getSessionId, sessionId)
                        .orderByAsc(MessagesDO::getMessageId))
                .stream().map(messagesDO -> ChatMessageRespDTO.builder()
                        .role(messagesDO.getRole())
                        .content(messagesDO.getContent())
                        .build())
                .toList();
    }

    /**
     * 根据会话id获取面试消息列表
     *
     * @param sessionId 会话id
     * @return List<InterviewMessageRespDTO> 面试消息列表
     */
    @Override
    public List<InterviewMessageRespDTO> getInterviewMessageBySessionId(String userId, Long sessionId) {
        requireInterview(userId, sessionId, null);
        return messagesMapper.selectList(Wrappers.lambdaQuery(MessagesDO.class)
                        .eq(MessagesDO::getSessionId, sessionId)
                        .orderByAsc(MessagesDO::getMessageId))
                .stream().map(messagesDO -> InterviewMessageRespDTO.builder()
                        .role(messagesDO.getRole())
                        .content(messagesDO.getContent())
                        .createTime(messagesDO.getCreateTime())
                        .build())
                .toList();
    }

    private boolean needsScore(String message, String answer) {
        return InterviewMessageBuilder.requestsReview(message) || answer.contains("totalScore")
                || answer.contains("面试结束，以下是本次复盘")
                || (answer.contains("总体评价") && answer.contains("进阶建议"));
    }

    private void checkTurn(SessionsDO session, String message) {
        boolean empty = StringUtils.isBlank(message);
        if (session.getStatus() == 1 && (empty || InterviewMessageBuilder.requestsReview(message)
                || message.strip().matches("(跳过|不会|下一题)[。！!？?]*"))) {
            throw new ClientException(INTERVIEW_FINISHED);
        }
        if (empty && messagesMapper.exists(Wrappers.lambdaQuery(MessagesDO.class)
                .eq(MessagesDO::getSessionId, session.getSessionId()))) {
            throw new ClientException("请输入面试回答");
        }
    }

    private SessionsDO requireInterview(String userId, Long id, Integer mode) {
        SessionsDO session = sessionsMapper.selectById(id);
        if (session == null || !userId.equals(session.getUserId()) || session.getIsDeleted() != 0) {
            throw new ClientException(SESSION_NOT_FOUND);
        }
        if ((session.getMode() != 1 && session.getMode() != 2)
                || (mode != null && !mode.equals(session.getMode()))) {
            throw new ClientException(SESSION_MODE_NOT_INTERVIEW);
        }
        return session;
    }

    /**
     * 预创建面试会话
     *
     * @param userId 用户id
     * @param mode   面试模式（1：后端面试、2：前端面试）
     * @return Long sessionId
     */
    @Override
    public Long createInterviewSession(String userId, Integer mode) {
        if (mode == null || (mode != 1 && mode != 2)) {
            throw new ClientException("面试模式不正确");
        }

        return transaction.execute(status -> {
            // 先锁定所属账号，再分配同日同岗位序号。事务不跨模型请求。
            if (sessionsMapper.lockOwner(userId) == null) {
                throw new ClientException(USER_NOT_FOUND);
            }
            SessionsDO newSession = SessionsDO.builder()
                    .userId(userId)
                    .title(generateInterviewTitle(userId, mode))
                    .mode(mode)
                    .isDeleted(0)
                    .status(0)
                    .interviewStartTime(OffsetDateTime.now())
                    .build();
            sessionsMapper.insert(newSession);
            return newSession.getSessionId();
        });
    }

    /**
     * 异步生成会话标题
     *
     * @param sessionId   会话id
     * @param userMessage 用户消息
     */
    private void generateTitleAsync(Long sessionId, String userMessage) {
        CompletableFuture.runAsync(() -> {
            try {
                // 构建系统提示词
                String prompt = ChatPrompt.GENERATE_TITLE_PROMPT.replace("{conversation}", userMessage);
                // 调用大模型生成标题
                String title = chatModel.chat(List.of(UserMessage.from(prompt)))
                        .aiMessage()
                        .text()
                        .trim();
                sessionsMapper.update(Wrappers.lambdaUpdate(SessionsDO.class)
                        .eq(SessionsDO::getSessionId, sessionId)
                        .set(SessionsDO::getTitle, title));
            } catch (Exception e) {
                // 吞掉异常，不影响主流程
            }
        });
    }

    /**
     * 生成面试标题
     *
     * @param userId 用户id
     * @param mode   模式：1（后端面试）、2（前端面试）
     * @return 面试标题
     */
    private String generateInterviewTitle(String userId, Integer mode) {
        String date = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy.MM.dd"));
        String prefix = date + "-" + (mode == 1 ? BACK_END_INTERVIEW : FRONT_END_INTERVIEW) + "-";
        return prefix + String.format("%02d", sessionsMapper.nextTitleNumber(userId, mode, prefix));
    }

    /**
     * 构建系统提示词（包含摘要上下文）
     *
     * @param sessionsDO 会话信息
     * @return 完整的系统提示词
     */
    private String buildSystemPrompt(SessionsDO sessionsDO) {
        Integer mode = sessionsDO.getMode();
        String systemPrompt = ChatPrompt.getSystemPrompt(mode);
        if (StringUtils.isNotBlank(sessionsDO.getLastCompress())) {
            systemPrompt += COMPRESS_HEADER + sessionsDO.getLastCompress();
        }
        return systemPrompt;
    }

    /**
     * 解析并保存面试评分数据
     *
     * @param userId     用户id
     * @param sessionId  会话id
     * @param mode       面试岗位
     * @param aiResponse AI 完整回复
     */
    private boolean parseAndSaveScore(String userId, int mode, Long sessionId, String aiResponse) {
        String jsonStr = null;

        // 优先：尝试从代码块中提取 JSON
        Matcher matcher = JSON_PATTERN.matcher(aiResponse);
        if (matcher.find()) {
            jsonStr = matcher.group(1);
        }

        // 兜底：从纯文本中提取完整 JSON（通过括号匹配）
        if (jsonStr == null) {
            jsonStr = extractJsonByBraceMatch(aiResponse);
        }

        if (jsonStr == null) {
            log.debug("无法从 AI 回复中提取 JSON（可能是非复盘阶段）, sessionId: {}", sessionId);
            return false;
        }

        ObjectMapper objectMapper = new ObjectMapper();
        try {
            JsonNode jsonNode = objectMapper.readTree(jsonStr);
            JsonNode scores = jsonNode.path("score");
            List<String> modules = ChatPrompt.scoreModules(mode == 1);
            if (!scores.isObject() || scores.size() != modules.size()
                    || !jsonNode.path("totalScore").isNumber()
                    || !List.of("evaluation", "advantages", "disadvantages", "suggestion").stream()
                    .allMatch(key -> jsonNode.path(key).isTextual() && !jsonNode.path(key).asText().isBlank())) {
                log.warn("复盘字段不符合评分模板");
                return false;
            }
            for (String module : modules) {
                JsonNode value = scores.path(module);
                if (!value.isInt() || value.intValue() < 0 || value.intValue() > 100) {
                    log.warn("复盘分项缺失或超出范围");
                    return false;
                }
            }
            Map<String, Integer> scoreMap = objectMapper.convertValue(scores, new TypeReference<>() {});
            int total = scoreMap.values().stream().mapToInt(Integer::intValue).sum() / modules.size();
            ScoresDO scoresDO = ScoresDO.builder()
                    .userId(userId)
                    .sessionId(sessionId)
                    .totalScore(total)
                    .score(scoreMap)
                    .evaluation(jsonNode.get("evaluation").asText())
                    .advantages(jsonNode.get("advantages").asText())
                    .disadvantages(jsonNode.get("disadvantages").asText())
                    .suggestion(jsonNode.get("suggestion").asText())
                    .build();
            // 先条件结束面试，再读取最终绑定的来源。并发结束只允许一份评分落库。
            boolean saved = Boolean.TRUE.equals(transaction.execute(status -> {
                int updated = sessionsMapper.update(Wrappers.lambdaUpdate(SessionsDO.class)
                        .eq(SessionsDO::getSessionId, sessionId).eq(SessionsDO::getUserId, userId)
                        .in(SessionsDO::getMode, 1, 2).eq(SessionsDO::getIsDeleted, 0)
                        .eq(SessionsDO::getStatus, 0).isNull(SessionsDO::getInterviewEndTime)
                        .set(SessionsDO::getStatus, 1).set(SessionsDO::getInterviewEndTime, OffsetDateTime.now()));
                if (updated == 1) {
                    scoresDO.setMonitorSource(sessionsMapper.selectById(sessionId).getMonitorSource());
                    scoresMapper.insert(scoresDO);
                }
                return updated == 1;
            }));
            if (saved && scoresDO.getMonitorSource() != null) {
                monitor.finish(userId, sessionId);
            }
            return saved;
        } catch (Exception e) {
            log.error("保存面试评分失败，异常类型 {}", e.getClass().getSimpleName());
            return false;
        }
    }

    /**
     * 将 MessagesDO 转换为 ChatMessage
     *
     * @param messagesDO 消息对象
     * @return ChatMessage 聊天消息对象
     */
    private ChatMessage toChatMessage(MessagesDO messagesDO) {
        return messagesDO.getRole().equals(MessageRoleEnum.USER.getCode()) ?
                UserMessage.from(messagesDO.getContent()) : AiMessage.from(messagesDO.getContent());
    }
}
