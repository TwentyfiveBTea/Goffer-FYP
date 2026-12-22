# @Author: TwentyfiveBTea
# @Date: 2026/12/22
# @Description: ESP32 固定网络与手机热点切换、限时配网及已验证配置保存
import binascii
import json
import network
import os
import socket
import time

import settings

ADDRESS = "192.168.4.1"
FILE = "wifi.json"
PAGE = """<!doctype html><html lang="zh-CN"><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>Goffer 设备配网</title>
<style>
body{font:16px/1.55 system-ui;background:#f3f6fc;color:#192c49;margin:24px auto;max-width:390px;padding:0 18px}
h1{font-size:25px}p{color:#526583;font-size:14px}form{background:white;padding:20px;border-radius:18px}
input,select,button{display:block;width:100%;box-sizing:border-box;border:1px solid #ccd6e5;
background:white;color:inherit;border-radius:9px;font:inherit;padding:10px;margin:6px 0 16px}
button{background:#215dd8;color:white;border:none;margin:22px 0 0}
</style><b>Goffer · ESP32-C3</b><h1>连接监测设备</h1>
<p>请选择 2.4 GHz 网络。两种网络各保存一组，连接成功后才会替换。</p>
<form method="post" action="/save" autocomplete="off">
<input type="hidden" name="token" value="{token}">
<label>网络类型<select name="kind"><option value="wifi">固定 Wi-Fi</option>
<option value="phone">手机热点</option></select></label>
<label>网络名称<input name="ssid" required maxlength="32" autocapitalize="off"></label>
<label>网络密码<input type="password" name="password" required minlength="8" maxlength="63" autocomplete="new-password"></label>
<label>电脑局域网 IP<input name="host" required placeholder="例如 192.168.1.20" value="{host}" maxlength="15"></label>
<button>保存并尝试连接</button></form>
<p>若用本机提供热点，提交后请立即开启个人热点。请在电脑的硬件监测页确认上线。</p></html>"""


def valid(profile):
    if not isinstance(profile, dict):
        return False
    if not all(isinstance(profile.get(k), str) and "\x00" not in profile[k]
               for k in ("ssid", "password", "host")):
        return False
    parts = profile["host"].split(".")
    if len(parts) != 4 or any(not x or len(x) > 3 or not x.isdigit() for x in parts):
        return False
    ip = [int(x) for x in parts]
    return (profile.get("kind") in ("wifi", "phone")
            and 1 <= len(profile["ssid"].encode()) <= 32
            and 8 <= len(profile["password"].encode()) <= 63
            and all(x <= 255 for x in ip) and ".".join(str(x) for x in ip) == profile["host"]
            and (ip[0] == 10 or ip[:2] == [192, 168] or (ip[0] == 172 and 16 <= ip[1] <= 31)))


def load():
    try:
        with open(FILE) as f:
            profiles = json.load(f)
        if isinstance(profiles, list):
            return [item for item in profiles[:2] if valid(item)]
    except (OSError, ValueError):
        pass
    legacy = dict(kind="wifi", ssid=getattr(settings, "SSID", ""),
                  password=getattr(settings, "PASSWORD", ""), host=settings.HOST)
    return [legacy] if valid(legacy) else []


def remember(profile, saved):
    profiles = [profile] + [item for item in saved if item["kind"] != profile["kind"]]
    if profiles != saved:
        with open(FILE + ".tmp", "w") as f:
            json.dump(profiles, f)
        os.rename(FILE + ".tmp", FILE)


def decode(raw):
    parts = raw.replace(b"+", b" ").split(b"%")
    value = bytearray(parts[0])
    for part in parts[1:]:
        if len(part) < 2:
            raise ValueError()
        value.append(int(part[:2], 16))
        value.extend(part[2:])
    return bytes(value).decode()


def request(conn, token):
    # 只接受配网地址的短表单，限制请求大小和等待时间。
    conn.settimeout(3)
    start = time.ticks_ms()
    data = b""
    while b"\r\n\r\n" not in data:
        if len(data) >= 3072 or time.ticks_diff(time.ticks_ms(), start) > 4000:
            raise ValueError()
        block = conn.recv(512)
        if not block:
            raise ValueError()
        data += block
    headers, body = data.split(b"\r\n\r\n", 1)
    lines = headers.split(b"\r\n")
    fields = {}
    for line in lines[1:]:
        key, value = line.split(b":", 1)
        fields[key.lower()] = value.strip()
    if fields.get(b"host") not in (b"192.168.4.1", b"192.168.4.1:80"):
        raise ValueError()
    if lines[0].startswith(b"GET / "):
        return None
    size = int(fields.get(b"content-length", b"0"))
    if (not lines[0].startswith(b"POST /save ") or not 0 < size <= 768
            or fields.get(b"content-type") != b"application/x-www-form-urlencoded"):
        raise ValueError()
    while len(body) < size:
        block = conn.recv(size - len(body))
        if not block or time.ticks_diff(time.ticks_ms(), start) > 5000:
            raise ValueError()
        body += block
    profile = {}
    for pair in body.split(b"&"):
        key, value = pair.split(b"=", 1)
        profile[key.decode()] = decode(value)
    if profile.pop("token", None) != token or len(profile) != 4 or not valid(profile):
        raise ValueError()
    return profile


def serve(conn, token):
    try:
        profile = request(conn, token)
        if profile:
            page = "正在尝试连接。若使用手机热点，请立即开启并让电脑加入。请在硬件监测页确认设备上线。"
        else:
            host = settings.HOST if settings.HOST != "127.0.0.1" else ""
            page = PAGE.replace("{token}", token).replace("{host}", host)
    except ValueError:
        profile = None
        page = "请返回检查网络名称、密码和电脑局域网 IP，或重新打开配网页。"
    conn.write(b"HTTP/1.0 200 OK\r\nContent-Type: text/html; charset=utf-8\r\n"
               b"Cache-Control: no-store\r\nX-Frame-Options: DENY\r\nConnection: close\r\n\r\n")
    conn.write(page.encode())
    return profile


def portal():
    ap = network.WLAN(network.AP_IF)
    server = socket.socket()
    token = binascii.hexlify(os.urandom(16)).decode()
    try:
        ap.active(True)
        ap.config(ssid="Goffer-" + settings.DEVICE[-6:], security=network.WLAN.SEC_WPA2,
                  key=settings.AP_PASSWORD)
        ap.ifconfig((ADDRESS, "255.255.255.0", ADDRESS, ADDRESS))
        server.bind((ADDRESS, 80))
        server.listen(1)
        server.settimeout(1)
        start = time.ticks_ms()
        while time.ticks_diff(time.ticks_ms(), start) < 180000:
            if time.ticks_diff(time.ticks_ms(), start) >= 60000 and not ap.isconnected():
                break
            try:
                conn, _ = server.accept()
                try:
                    profile = serve(conn, token)
                    if profile:
                        time.sleep_ms(500)
                        return profile
                finally:
                    conn.close()
            except OSError:
                continue
    finally:
        server.close()
        ap.active(False)


def connect(open_session):
    wifi = network.WLAN(network.STA_IF)
    wifi.active(True)
    saved = load()
    pending = None
    while True:
        for profile in ([pending] if pending else []) + saved:
            try:
                wifi.disconnect()
                wifi.connect(profile["ssid"], profile["password"])
                for _ in range(100):
                    if wifi.isconnected() and wifi.config("ssid") == profile["ssid"]:
                        session = open_session(profile["host"])
                        try:
                            remember(profile, saved)
                        except OSError:
                            print("WiFi profile not saved")
                        return session
                    time.sleep_ms(200)
            except Exception as error:
                print("network unavailable", type(error).__name__)
        wifi.disconnect()
        pending = portal()
        if pending and pending["kind"] == "phone":
            time.sleep(15)
