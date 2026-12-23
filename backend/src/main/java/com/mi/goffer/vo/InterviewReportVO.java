package com.mi.goffer.vo;

import lombok.Builder;
import lombok.Getter;

import java.util.List;
import java.util.Map;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/23
 * @Description: 本人单场面试复盘，时间均以毫秒表示
 */
@Getter
@Builder
public class InterviewReportVO {
    private String sessionId;
    private String title;
    private long start;
    private long end;
    private boolean finished;
    private Integer totalScore;
    private Map<String, Integer> scores;
    private String evaluation;
    private String advantages;
    private String disadvantages;
    private String suggestion;
    private String source;
    private List<Point> points;
    private List<Question> questions;
    private Metric heart;
    private Metric oxygen;
    private List<String> statements;
    private String psychologyStatus;
    private Map<String, Object> psychology;

    /**
     * 一个测量时刻，两项指标可独立缺失。断流后重新开始一段曲线。
     */
    @Getter
    @Builder
    public static class Point {
        private long time;
        private Integer heart;
        private Double oxygen;
        private boolean gap;
    }

    /**
     * 有效秒数及其占整个统计区间的百分比。
     */
    @Getter
    @Builder
    public static class Metric {
        private double average;
        private double min;
        private double max;
        private double seconds;
        private double percent;
    }

    /**
     * 从面试官本次发言到下一次发言或面试结束。
     */
    @Getter
    @Builder
    public static class Question {
        private String text;
        private long start;
        private long end;
        private Metric heart;
        private Metric oxygen;
    }
}
