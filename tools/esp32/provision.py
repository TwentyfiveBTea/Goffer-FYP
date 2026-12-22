# @Author: TwentyfiveBTea
# @Date: 2026/12/22
# @Description: 为一套 ESP32-C3、本机后端和独立 EMQX TLS 监听生成隔离配置
import argparse
import ipaddress
import os
from pathlib import Path
import re
import secrets
import subprocess


def openssl(*args):
    subprocess.run(["openssl", *args], check=True, stdout=subprocess.DEVNULL)


def issue(name, cn, usage, extra=""):
    key = name + ".key"
    csr = name + ".csr"
    openssl("genpkey", "-algorithm", "EC", "-pkeyopt", "ec_paramgen_curve:P-256", "-out", key)
    openssl("req", "-new", "-key", key, "-subj", "/CN=" + cn, "-out", csr)
    Path("extensions").write_text("basicConstraints=critical,CA:FALSE\nkeyUsage=critical,digitalSignature\n"
                                  "extendedKeyUsage=" + usage + "\n" + extra)
    openssl("x509", "-req", "-in", csr, "-CA", "ca.pem", "-CAkey", "ca.key", "-CAcreateserial",
            "-out", name + ".pem", "-days", "365", "-extfile", "extensions")
    Path(csr).unlink()


def prepare(root, device, ip):
    # 不覆盖已有身份，不把私钥放进仓库。只将 broker 子目录提供给 EMQX。
    os.umask(0o077)
    root.mkdir(parents=True, exist_ok=False)
    os.chdir(root)
    for sub in ("broker", "board", "backend"):
        Path(sub).mkdir()
    openssl("req", "-x509", "-newkey", "ec", "-pkeyopt", "ec_paramgen_curve:P-256", "-nodes",
            "-subj", "/CN=Goffer sensor CA", "-days", "730", "-keyout", "ca.key", "-out", "ca.pem",
            "-addext", "basicConstraints=critical,CA:TRUE")
    issue("broker/server", "localhost", "serverAuth",
          "subjectAltName=DNS:localhost,IP:127.0.0.1,DNS:goffer-sensor.local\n")
    issue("backend/client", "goffer-backend", "clientAuth")
    issue("board/device", device, "clientAuth")
    Path("extensions").unlink()
    Path("backend/password").write_text(secrets.token_hex(24))
    openssl("pkcs12", "-export", "-inkey", "backend/client.key", "-in", "backend/client.pem",
            "-certfile", "ca.pem", "-out", "backend/client.p12", "-passout", "file:backend/password")
    openssl("x509", "-in", "ca.pem", "-outform", "DER", "-out", "board/ca.der")
    for sub in ("broker", "backend"):
        Path(sub, "ca.pem").write_bytes(Path("ca.pem").read_bytes())
    Path("backend/id").write_text(device)
    Path("board/settings.py").write_text(f'DEVICE = "{device}"\nHOST = "{ip}"\nAP_PASSWORD = "{secrets.token_hex(10)}"\n')
    Path("register.sql").write_text(
        "INSERT INTO devices (device_id, device_name, device_type, firmware_version)\n"
        f"VALUES ('{device}', 'ESP32-C3 + MAX30102', 'MAX30102', 'goffer-ppg-1')\n"
        "ON CONFLICT (device_id) DO NOTHING;\n")
    prefix = "goffer/" + device + "/"
    upload = ", ".join('"' + prefix + name + '"' for name in ("status", "heartbeat", "reply", "ppg"))
    command = '"' + prefix + 'command"'
    Path("broker/acl.conf").write_text(f'''{{allow, {{username, "{device}"}}, publish, [{upload}]}}.
{{allow, {{username, "{device}"}}, subscribe, [{command}]}}.
{{allow, {{username, "goffer-backend"}}, subscribe, [{upload}]}}.
{{allow, {{username, "goffer-backend"}}, publish, [{command}]}}.
{{deny, all}}.
''')
    Path("broker/base.hocon").write_text('''listeners.tcp.default.enable = false
listeners.ws.default.enable = false
listeners.wss.default.enable = false
listeners.ssl.default {
  bind = "0.0.0.0:8883"
  ssl_options {
    certfile = "/opt/sensor/server.pem"
    keyfile = "/opt/sensor/server.key"
    cacertfile = "/opt/sensor/ca.pem"
    verify = verify_peer
    fail_if_no_peer_cert = true
  }
}
mqtt.peer_cert_as_username = cn
mqtt.peer_cert_as_clientid = cn
authorization {
  no_match = deny
  deny_action = disconnect
  sources = [{type = file, enable = true, path = "/opt/sensor/acl.conf"}]
}
''')
    # 父目录仅当前用户可访问，容器内 emqx 用户需要读权限。
    Path("broker").chmod(0o755)
    for file in Path("broker").iterdir():
        file.chmod(0o644)
    ports = '      - "127.0.0.1:8883:8883"'
    if ip != "127.0.0.1":
        ports += f'\n      - "{ip}:8883:8883"'
    Path("compose.yaml").write_text(f'''name: goffer-sensor
services:
  sensor:
    image: emqx/emqx:6.3.3
    hostname: sensor
    ports:
{ports}
    volumes:
      - ./broker:/opt/sensor:ro
      - ./broker/base.hocon:/opt/emqx/etc/base.hocon:ro
''')
    print("HARDWARE_SENSOR_DIRECTORY=" + str(root / "backend"))


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("directory", type=Path)
    parser.add_argument("device")
    parser.add_argument("--lan-ip", default="127.0.0.1")
    args = parser.parse_args()
    root = args.directory.expanduser().resolve()
    if root.is_relative_to(Path(__file__).resolve().parents[2]):
        parser.error("证书目录必须在仓库外")
    if not re.fullmatch("esp32c3-[a-f0-9]{12}", args.device):
        parser.error("请核对开发板输出的设备编号")
    ip = ipaddress.IPv4Address(args.lan_ip)
    if str(ip) != "127.0.0.1" and not any(ip in ipaddress.ip_network(net) for net in
                                          ("10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16")):
        parser.error("仅允许回环地址或明确的局域网私有地址")
    prepare(root, args.device, str(ip))
