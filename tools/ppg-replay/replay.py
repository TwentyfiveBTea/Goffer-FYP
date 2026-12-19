# @Author: TwentyfiveBTea
# @Date: 2026/12/19
# @Description: 按原采样频率循环回放 MAX30102 红光和红外数据到本机 EMQX
import argparse
import json
import os
from pathlib import Path
import re
import time
from uuid import uuid4

import paho.mqtt.client as mqtt

RATE = 25
PERIOD_MS = 1000 // RATE
DEFAULT_FILE = Path.home() / ".local/share/goffer-esp/pulse.log"


def load_samples(path):
    lines = path.read_text(encoding="utf-8").splitlines()
    start = lines.index("RED IR") + 1
    samples = []
    for number, line in enumerate(lines[start:], start + 1):
        if re.fullmatch(r"ms \d+", line) and number == len(lines):
            break
        pair = line.split()
        if len(pair) != 2 or not all(v.isdecimal() and int(v) < 2**18 for v in pair):
            raise ValueError(f"第 {number} 行需要两个 18 位无符号整数")
        samples.append(list(map(int, pair)))
    if not samples:
        raise ValueError("采样记录为空")
    return samples


def packets(samples, device, start_ms):
    session = uuid4().hex
    for offset in range(0, len(samples), RATE):
        yield {
            "deviceId": device, "sessionId": session, "source": "REPLAY",
            "timestamp": start_ms + offset * PERIOD_MS,
            "sequence": offset // RATE + 1, "sampleRate": RATE,
            "samples": samples[offset:offset + RATE],
        }


def replay(client, samples, device, rounds):
    topic = f"goffer/{device}/ppg"
    print(f"{topic} | {len(samples)} 组/轮 | {RATE} Hz", flush=True)
    completed = 0
    while not rounds or completed < rounds:
        start = time.monotonic()
        sent = 0
        for packet in packets(samples, device, time.time_ns() // 1_000_000):
            sent += len(packet["samples"])
            time.sleep(max(0, start + sent / RATE - time.monotonic()))
            info = client.publish(topic, json.dumps(packet, separators=(",", ":")), qos=1)
            info.wait_for_publish(timeout=5)
            if not info.is_published():
                raise TimeoutError("未收到 EMQX 发布确认")
        completed += 1
        if completed == 1 or rounds:
            print(f"已确认第 {completed} 轮，{sent} 组", flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--file", type=Path, default=DEFAULT_FILE)
    parser.add_argument("--device", default="replay-001")
    parser.add_argument("--port", type=int, default=1883)
    parser.add_argument("--rounds", type=int, default=0, help="0 表示持续回放")
    args = parser.parse_args()
    if not re.fullmatch(r"[A-Za-z0-9_-]{1,48}", args.device) or args.rounds < 0:
        parser.error("设备名仅允许字母、数字、下划线和短横线，轮数不能为负")
    try:
        samples = load_samples(args.file)
    except (OSError, ValueError) as error:
        parser.error(str(error))

    client = mqtt.Client(mqtt.CallbackAPIVersion.VERSION2, client_id=f"ppg-{args.device}")
    if os.getenv("MQTT_USERNAME"):
        client.username_pw_set(os.environ["MQTT_USERNAME"], os.getenv("MQTT_PASSWORD"))
    try:
        client.connect("127.0.0.1", args.port)
        client.loop_start()
        deadline = time.monotonic() + 5
        while not client.is_connected():
            if time.monotonic() >= deadline:
                raise TimeoutError("EMQX 连接失败，请检查认证配置")
            time.sleep(0.05)
        replay(client, samples, args.device, args.rounds)
    except KeyboardInterrupt:
        pass
    finally:
        client.disconnect()
        client.loop_stop()


if __name__ == "__main__":
    main()
