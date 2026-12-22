package com.mi.goffer.service.impl.hardware;

import com.mi.goffer.common.enums.MonitorSourceEnum;
import com.mi.goffer.dao.mapper.DevicesMapper;
import lombok.Getter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/22
 * @Description: 从本机可信配置建立独立设备流，禁止通过上报自动注册
 */
@Getter
@Component
public class HardwareStreams {

    private final List<PpgStream> all;

    public HardwareStreams(DevicesMapper devices, DeviceLeaseStore leases,
                           @Value("${hardware.sensor.directory:}") String directory) throws IOException {
        PpgStream replay = new PpgStream("replay-001", MonitorSourceEnum.REPLAY, devices, leases);
        if (directory.isBlank()) {
            all = List.of(replay);
            return;
        }
        Path base = Path.of(directory);
        String id = Files.readString(base.resolve("id")).strip();
        if (!id.matches("esp32c3-[a-f0-9]{12}")) {
            throw new IllegalArgumentException("实体设备编号格式错误");
        }
        all = List.of(replay, new SensorStream(id, devices, leases, base));
    }

    public PpgStream find(String id) {
        return all.stream().filter(item -> item.getDeviceId().equals(id)).findFirst().orElse(null);
    }
}
