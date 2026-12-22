package com.mi.goffer.service.impl.hardware;

import com.mi.goffer.dto.resp.HardwareFrameRespDTO;

import java.util.List;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/22
 * @Description: 对连续的 25 Hz 回放窗口估算脉搏周期和双通道信号比值，仅供本机演示
 */
final class PpgEstimator {

    private PpgEstimator() {
    }

    /**
     * 去除缓慢基线后查找红外信号的自相关峰。任一项不可靠时只保留有效项。
     */
    static void estimate(List<int[]> samples, long duration, HardwareFrameRespDTO.HardwareFrameRespDTOBuilder frame) {
        if (samples.size() < 200 || duration <= 0) {
            return;
        }
        double rate = (samples.size() - 1) * 1000.0 / duration;
        if (Math.abs(rate - 25) > 1) {
            return;
        }
        double[] ir = detrend(samples, 1);
        double[] red = detrend(samples, 0);
        double irAc = rms(ir);
        double irDc = samples.stream().mapToInt(pair -> pair[1]).average().orElse(0);
        if (irAc < 2 || irDc <= 0 || irAc / irDc > 0.2 || samples.stream().anyMatch(p -> p[1] == 0 || p[1] == 262143)) {
            return;
        }
        double[] scores = new double[40];
        double best = 0;
        for (int lag = 7; lag < scores.length; lag++) {
            scores[lag] = correlation(ir, ir, lag);
            best = Math.max(best, scores[lag]);
        }
        frame.signalQuality(1);
        for (int lag = 8; lag <= 38; lag++) {
            if (scores[lag] < Math.max(0.55, best * 0.9) || scores[lag] <= scores[lag - 1] || scores[lag] < scores[lag + 1]) {
                continue;
            }
            double offset = 0.5 * (scores[lag - 1] - scores[lag + 1])
                    / (scores[lag - 1] - 2 * scores[lag] + scores[lag + 1]);
            frame.heartRate((int) Math.round(60 * rate / (lag + offset)));
            if (correlation(red, ir, 0) < 0.75 || samples.stream().anyMatch(p -> p[0] == 0 || p[0] == 262143)) {
                return;
            }
            double redDc = samples.stream().mapToInt(pair -> pair[0]).average().orElse(0);
            double ratio = rms(red) * irDc / (irAc * redDc);
            // MAX3010x 参考曲线的近似式。未做实物标定，不输出超出可用范围的数值。
            double estimate = -45.060 * ratio * ratio + 30.354 * ratio + 94.845;
            if (ratio >= 0.3 && ratio <= 1.5 && estimate > 0 && estimate <= 100) {
                frame.oxygenEstimate(Math.round(estimate * 10) / 10.0).signalQuality(2);
            }
            return;
        }
    }

    private static double[] detrend(List<int[]> samples, int channel) {
        double[] values = new double[samples.size() - 20];
        for (int i = 0; i < values.length; i++) {
            int sum = 0;
            for (int j = i; j <= i + 20; j++) {
                sum += samples.get(j)[channel];
            }
            values[i] = samples.get(i + 10)[channel] - sum / 21.0;
        }
        return values;
    }

    private static double rms(double[] values) {
        double sum = 0;
        for (double value : values) {
            sum += value * value;
        }
        return Math.sqrt(sum / values.length);
    }

    private static double correlation(double[] x, double[] y, int lag) {
        double xx = 0;
        double yy = 0;
        double xy = 0;
        for (int i = lag; i < x.length; i++) {
            xx += x[i] * x[i];
            yy += y[i - lag] * y[i - lag];
            xy += x[i] * y[i - lag];
        }
        return xx == 0 || yy == 0 ? 0 : xy / Math.sqrt(xx * yy);
    }
}
