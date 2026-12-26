# @Author: TwentyfiveBTea
# @Date: 2026/12/22
# @Description: ESP32-C3 指尖采集，空闲时关闭 MAX30102，仅响应当前 TLS 连接上的采集指令
import binascii
import json
import machine
import ntptime
import os
import ssl
import time
from umqtt.simple import MQTTClient

import settings
import wifi_setup

DEVICE = "esp32c3-" + binascii.hexlify(machine.unique_id()).decode()
PREFIX = ("goffer/" + DEVICE + "/").encode()
EPOCH_MS = 946684800000 if time.gmtime(0)[0] == 2000 else 0


def now():
    return time.time_ns() // 1000000 + EPOCH_MS


class Sensor:
    def __init__(self):
        self.bus = machine.SoftI2C(sda=machine.Pin(8), scl=machine.Pin(9), freq=100000)
        if 0x57 not in self.bus.scan() or self.read(0xff)[0] != 0x15:
            raise ValueError("MAX30102")
        self.stop()

    def read(self, reg, size=1):
        return self.bus.readfrom_mem(0x57, reg, size)

    def write(self, reg, value):
        self.bus.writeto_mem(0x57, reg, bytes([value]))

    def stop(self):
        self.write(9, 0x83)

    def start(self):
        self.write(9, 0x40)
        time.sleep_ms(100)
        # 每 4 次平均，100 Hz 转为 25 Hz，FIFO 按红光、红外顺序输出。
        for reg, value in ((4, 0), (5, 0), (6, 0), (8, 0x40), (10, 0x27),
                           (12, 0x24), (13, 0x24), (9, 3)):
            self.write(reg, value)

    def drain(self):
        if self.read(5)[0]:
            raise OSError("FIFO overflow")
        count = (self.read(4)[0] - self.read(6)[0]) & 31
        pairs = []
        for _ in range(count):
            pair = self.read(7, 6)
            pairs.append([int.from_bytes(pair[:3], "big") & 0x3ffff,
                          int.from_bytes(pair[3:], "big") & 0x3ffff])
        return pairs


class Collector:
    def __init__(self, sensor, client):
        self.sensor = sensor
        self.client = client
        self.session = binascii.hexlify(os.urandom(16)).decode()
        self.task = ""
        self.command_time = 0
        self.pending = None
        self.samples = []

    def encode(self, **fields):
        fields.update(deviceId=DEVICE, source="REAL", sessionId=self.session,
                      firmware="goffer-ppg-1")
        return json.dumps(fields).encode()

    def command(self, topic, raw):
        if topic != PREFIX + b"command" or len(raw) > 1024:
            return
        try:
            msg = json.loads(raw)
        except ValueError:
            return
        if not isinstance(msg, dict) or msg.get("deviceId") != DEVICE or msg.get("sessionId") != self.session:
            return
        stamp = msg.get("timestamp")
        task = msg.get("collectionId")
        if not isinstance(stamp, int) or stamp <= self.command_time or abs(now() - stamp) > 5000:
            return
        if not isinstance(task, str) or len(task) > 64 or msg.get("action") != ("START" if task else "STOP"):
            return
        self.command_time = stamp
        self.pending = msg

    def tick(self):
        if self.pending:
            msg = self.pending
            self.pending = None
            task = msg["collectionId"]
            if task != self.task:
                self.sensor.stop()
                self.samples = []
                self.task = task
                if task:
                    self.sensor.start()
                    self.timestamp = now()
                    self.sequence = 0
            self.client.publish(PREFIX + b"reply", self.encode(
                action=msg["action"], collectionId=task, commandTime=self.command_time, ok=True))
        if not self.task:
            return
        if now() - self.command_time > 10000:
            raise OSError("controller timeout")
        self.samples.extend(self.sensor.drain())
        if len(self.samples) >= 10:
            # 以 FIFO 顺序定位每对信号。时钟漂移过大时重建连接，避免拼接失真的窗口。
            drift = now() - self.timestamp - len(self.samples) * 40
            if abs(drift) > 800:
                raise OSError("sample clock drift")
            # 轮询抖动不足一个采样周期时不调整。缓慢跟踪传感器与主机的频差。
            if abs(drift) > 40:
                self.timestamp += 1 if drift > 0 else -1
            self.sequence += 1
            self.client.publish(PREFIX + b"ppg", self.encode(
                collectionId=self.task, timestamp=self.timestamp, sequence=self.sequence,
                sampleRate=25, samples=self.samples[:10]))
            self.timestamp += 400
            del self.samples[:10]

    def open(self):
        self.client.set_callback(self.command)
        self.client.set_last_will(PREFIX + b"status", self.encode(online=False), qos=1)
        self.client.connect(timeout=5)
        self.client.subscribe(PREFIX + b"command", qos=1)

    def run(self):
        last = now()
        self.client.publish(PREFIX + b"status", self.encode(online=True, timestamp=last))
        while True:
            self.client.check_msg()
            self.tick()
            if now() - last >= 5000:
                last = now()
                self.client.publish(PREFIX + b"heartbeat", self.encode(online=True, timestamp=last))
            time.sleep_ms(20)


class BrokerTLS:
    # TCP 按配网地址连接，认证始终校验本设备 CA 签发的固定服务名。
    def __init__(self):
        self.context = ssl.SSLContext(ssl.PROTOCOL_TLS_CLIENT)
        self.context.verify_mode = ssl.CERT_REQUIRED
        with open("ca.der", "rb") as ca:
            self.context.load_verify_locations(cadata=ca.read())
        self.context.load_cert_chain("device.pem", "device.key")

    def wrap_socket(self, sock, server_hostname):
        return self.context.wrap_socket(sock, server_hostname="goffer-sensor.local")


def connect(sensor, host):
    ntptime.settime()
    client = MQTTClient(DEVICE.encode(), host, port=8883, keepalive=20, ssl=BrokerTLS())
    collector = Collector(sensor, client)
    try:
        collector.open()
        return collector
    except Exception:
        if client.sock:
            client.sock.close()
        raise


def main():
    if DEVICE != settings.DEVICE:
        raise ValueError("device id mismatch")
    while True:
        try:
            sensor = Sensor()
            collector = wifi_setup.connect(lambda host: connect(sensor, host))
            try:
                collector.run()
            finally:
                sensor.stop()
                collector.client.sock.close()
        except Exception as error:
            print("sensor reconnect", type(error).__name__)
            time.sleep(3)


if __name__ == "__main__":
    main()
