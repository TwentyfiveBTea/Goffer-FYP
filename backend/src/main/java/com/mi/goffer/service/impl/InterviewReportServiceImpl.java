package com.mi.goffer.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.mi.goffer.common.convention.exception.ClientException;
import com.mi.goffer.dao.entity.MessagesDO;
import com.mi.goffer.dao.entity.ScoresDO;
import com.mi.goffer.dao.entity.SessionsDO;
import com.mi.goffer.dao.mapper.MessagesMapper;
import com.mi.goffer.dao.mapper.ScoresMapper;
import com.mi.goffer.dao.mapper.SessionsMapper;
import com.mi.goffer.dto.req.ReflectionDTO;
import com.mi.goffer.service.InterviewReportService;
import com.mi.goffer.vo.InterviewReportVO;
import com.mi.goffer.vo.InterviewReportVO.Metric;
import com.mi.goffer.vo.InterviewReportVO.Point;
import com.mi.goffer.vo.InterviewReportVO.Question;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.DoubleSummaryStatistics;
import java.util.List;
import java.util.function.Function;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/23
 * @Description: 按本人、会话、设备和来源组装单场复盘
 */
@Service
@RequiredArgsConstructor
public class InterviewReportServiceImpl implements InterviewReportService {
    private final SessionsMapper sessions;
    private final ScoresMapper scores;
    private final MessagesMapper messages;
    private final JdbcTemplate jdbc;
    private final InterviewReflection reflection;

    private SessionsDO owned(String user, Long id) {
        SessionsDO session = sessions.selectOne(Wrappers.lambdaQuery(SessionsDO.class)
                .eq(SessionsDO::getUserId, user).eq(SessionsDO::getSessionId, id)
                .in(SessionsDO::getMode, 1, 2).eq(SessionsDO::getIsDeleted, 0));
        if (session == null) {
            throw new ClientException("面试不存在或不可访问");
        }
        return session;
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public InterviewReportVO get(String user, Long id) {
        SessionsDO session = owned(user, id);
        ScoresDO score = scores.selectOne(Wrappers.lambdaQuery(ScoresDO.class)
                .eq(ScoresDO::getUserId, user).eq(ScoresDO::getSessionId, id)
                .orderByDesc(ScoresDO::getCreateTime).last("LIMIT 1"));
        long start = session.getInterviewStartTime() == null ? session.getCreateTime().getTime()
                : session.getInterviewStartTime().toInstant().toEpochMilli();
        long end = session.getInterviewEndTime() != null ? session.getInterviewEndTime().toInstant().toEpochMilli()
                : score == null ? System.currentTimeMillis() : score.getCreateTime().getTime();
        end = Math.max(start, end);
        String source = session.getMonitorSource() == null ? null : session.getMonitorSource().getCode();
        List<Point> points = source == null ? List.of() : points(session, source, start, end);
        List<MessagesDO> rows = messages.selectList(Wrappers.lambdaQuery(MessagesDO.class)
                .eq(MessagesDO::getSessionId, id).orderByAsc(MessagesDO::getCreateTime, MessagesDO::getMessageId));
        List<MessagesDO> prompts = rows.stream().filter(row -> "interviewer".equals(row.getRole()))
                .filter(row -> !row.getContent().contains("\"totalScore\"") && !row.getContent().startsWith("面试结束"))
                .filter(row -> !InterviewMessageBuilder.questionText(row.getContent()).isBlank())
                .toList();
        List<Question> questions = new ArrayList<>();
        for (int i = 0; i < prompts.size(); i++) {
            MessagesDO prompt = prompts.get(i);
            long from = Math.clamp(prompt.getCreateTime().getTime(), start, end);
            long until = i + 1 == prompts.size() ? end
                    : Math.clamp(prompts.get(i + 1).getCreateTime().getTime(), from, end);
            questions.add(Question.builder().text(InterviewMessageBuilder.questionText(prompt.getContent())).start(from).end(until)
                    .heart(metric(points, from, until, Point::getHeart))
                    .oxygen(metric(points, from, until, Point::getOxygen)).build());
        }
        var report = InterviewReportVO.builder().sessionId(id.toString()).title(session.getTitle())
                .start(start).end(end).finished(session.getStatus() == 1).source(source)
                .points(points).questions(questions).statements(reflection.statements(rows))
                .heart(metric(points, start, end, Point::getHeart))
                .oxygen(metric(points, start, end, Point::getOxygen)).psychologyStatus("UNAVAILABLE");
        if (score != null) {
            String status = reflection.status(score);
            report.totalScore(score.getTotalScore()).scores(score.getScore()).evaluation(score.getEvaluation())
                    .advantages(score.getAdvantages()).disadvantages(score.getDisadvantages())
                    .suggestion(score.getSuggestion()).psychologyStatus(status);
            if ("COMPLETED".equals(status)) {
                report.psychology(score.getPsychologyResult());
            }
        }
        return report.build();
    }

    private List<Point> points(SessionsDO session, String source, long start, long end) {
        List<Point> result = new ArrayList<>();
        jdbc.query("""
                SELECT measurement_time, heart_rate, blood_oxygen::double precision, collection_id,
                       lag(collection_id) OVER (ORDER BY measurement_time, vital_signs_id) AS previous
                FROM vital_signs WHERE session_id=? AND user_id=? AND device_id=? AND monitor_source=?
                ORDER BY measurement_time, vital_signs_id
                """, rs -> {
            long time = rs.getTimestamp(1).getTime();
            if (time >= start && time <= end) {
                boolean gap = !result.isEmpty() && (time - result.getLast().getTime() > 1500
                        || !rs.getString(4).equals(rs.getString(5)));
                result.add(Point.builder().time(time).heart(rs.getObject(2, Integer.class))
                        .oxygen(rs.getObject(3, Double.class)).gap(gap).build());
            }
        }, session.getSessionId(), session.getUserId(), session.getDeviceId(), source);
        return result;
    }

    /**
     * 一秒一条，每项单独统计。有效时间截到下个采样点或区间末尾，不跨越缺口。
     */
    private Metric metric(List<Point> points, long start, long end, Function<Point, Number> value) {
        DoubleSummaryStatistics stats = new DoubleSummaryStatistics();
        long duration = 0;
        for (int i = 0; i < points.size(); i++) {
            Point point = points.get(i);
            if (point.getTime() >= end) {
                break;
            }
            Number reading = value.apply(point);
            if (point.getTime() < start || reading == null) {
                continue;
            }
            stats.accept(reading.doubleValue());
            long until = i + 1 < points.size() ? Math.min(end, points.get(i + 1).getTime()) : end;
            duration += Math.min(1000, until - point.getTime());
        }
        return stats.getCount() == 0 ? null : Metric.builder().average(stats.getAverage())
                .min(stats.getMin()).max(stats.getMax()).seconds(duration / 1000.0)
                .percent(100.0 * duration / (end - start)).build();
    }

    @Override
    public void reflect(String user, Long id, ReflectionDTO request) {
        if (owned(user, id).getStatus() != 1 || !Boolean.TRUE.equals(request.getConsent())) {
            throw new ClientException("请在面试完成后确认授权");
        }
        reflection.submit(user, id, request.getStatement().strip());
    }

    @Override
    @Transactional
    public void delete(String user, Long id, boolean permanent) {
        int updated = jdbc.update("""
                UPDATE sessions SET is_deleted=1 WHERE user_id=? AND session_id=? AND mode IN (1,2)
                AND status=1 AND (is_deleted=0 OR ?)
                """, user, id, permanent);
        if (updated != 1) {
            throw new ClientException("面试未结束或不可访问");
        }
        if (permanent) {
            jdbc.update("DELETE FROM vital_signs WHERE user_id=? AND session_id=?", user, id);
            jdbc.update("DELETE FROM scores WHERE user_id=? AND session_id=?", user, id);
            jdbc.update("DELETE FROM messages WHERE session_id=?", id);
            jdbc.update("DELETE FROM sessions WHERE user_id=? AND session_id=?", user, id);
        }
    }
}
