package com.mi.goffer.common.constant;

/**
 * @Author: TwentyFiveBTea
 * @Date: 2026/3/23 16:11
 * @Description: 大模型配置常量类
 */
public class ChatConstant {

    /**
     * 普通对话压缩触发阈值
     */
    public static final int CHAT_COMPRESS_TRIGGER_TURNS = 8;

    /**
     * 面试对话压缩触发阈值
     */
    public static final int INTERVIEW_COMPRESS_TRIGGER_TURNS = 12;

    /**
     * 摘要头部
     */
    public static final String COMPRESS_HEADER = """
            【上下文摘要】
            """;

    /**
     * 默认标题
     */
    public static final String DEFAULT_TITLE = "新会话";

    /**
     * 前端面试
     */
    public static final String FRONT_END_INTERVIEW = "前端面试";

    /**
     * 后端面试
     */
    public static final String BACK_END_INTERVIEW = "后端面试";
}
