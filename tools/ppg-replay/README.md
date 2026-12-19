# MAX30102 本机回放

在仓库根目录运行。原始记录由本机保存，请勿提交个人采样数据。

```sh
D="$HOME/.local/share/goffer-esp"
python3 -m venv "$D/mqtt-env"
"$D/mqtt-env/bin/python" -m pip install -r tools/ppg-replay/requirements.txt
"$D/mqtt-env/bin/python" tools/ppg-replay/replay.py
```

默认从 `~/.local/share/goffer-esp/pulse.log` 的 `RED IR` 行之后读取两列整数，忽略末尾的耗时行。可用 `--file` 指定其他同格式的 25 Hz 记录。用 Ctrl+C 停止，或用 `--rounds 2` 限定轮数。若已有后台实例，先运行 `launchctl remove local.goffer.ppg-replay`，也可用 `--device replay-002` 避免客户端 ID 冲突。

仅连接本机 127.0.0.1，默认端口 1883，可用 `--port` 修改。认证可通过环境变量 `MQTT_USERNAME` 和 `MQTT_PASSWORD` 配置。连接失败或发布未确认时退出并报错。

订阅 `goffer/replay-001/ppg`，QoS 1，不保留。订阅后等待下一包。下方为只有两组样本的尾包示例。

```json
{"deviceId":"replay-001","sessionId":"example","source":"REPLAY","timestamp":1797603000000,"sequence":21,"sampleRate":25,"samples":[[123,456],[124,457]]}
```

- 每组为 [RED, IR]。timestamp 是本包首组数据的回放 Unix 毫秒时间，第 i 组加 i × 40 毫秒，i 从 0 开始。采满一包再发送。
- 每轮 504 组，按 25 Hz 重建为 20.16 秒，前 20 包各 25 组，第 21 包 4 组。每轮更换 sessionId，sequence 从 1 开始。
- 消费端按 deviceId、sessionId、sequence 去重。切换会话时重置波形窗口，按 source 隔离回放数据。
- 在本目录运行 `~/.local/share/goffer-esp/mqtt-env/bin/python -B -m unittest -v` 可离线测试。
