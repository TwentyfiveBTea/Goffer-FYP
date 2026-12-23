package com.mi.goffer.service;

import com.mi.goffer.dto.req.ReflectionDTO;
import com.mi.goffer.vo.InterviewReportVO;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/23
 * @Description: 本人面试报告及授权自述回顾
 */
public interface InterviewReportService {
    InterviewReportVO get(String user, Long id);

    void reflect(String user, Long id, ReflectionDTO request);

    void delete(String user, Long id, boolean permanent);
}
