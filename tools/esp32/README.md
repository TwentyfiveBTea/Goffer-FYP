# ESP32-C3 + MAX30102 独立监测

默认只运行本机回放。实体设备使用独立 EMQX 实例和双向 TLS，后端在宿主机运行。首次用数据线写入程序和证书，再通过设备热点配网。以后开机自动连网，在「硬件监测」中选择在线设备并点击连接即可，无需屏幕或配对码。当前仅验证过软件及模拟信号，实物待验收。

## 首次准备

1. 断电核对模块供电与接线。固件采用 SDA GPIO8、SCL GPIO9、I²C 地址 0x57。板端需支持 MicroPython 的 network.WLAN.SEC_WPA2、ssl.SSLContext、ntptime、time.time_ns 和 umqtt.simple。确认已有程序已备份，再操作板载文件。
2. 电脑安装 Python 3.9+、OpenSSL 3、Docker Compose 和 mpremote。接数据线，读取本板编号，核对后使用完整输出。不要填写示例编号或使用回放编号。

```sh
mpremote exec 'import machine,binascii; print("esp32c3-"+binascii.hexlify(machine.unique_id()).decode())'
```

3. 在仓库根目录运行以下命令。将 DEVICE_ID 改成刚读取的编号，LAN_IP 改成电脑在开发板可访问的可信局域网中的 IPv4 地址。建议固定该地址，并用防火墙仅允许开发板访问 8883。省略 `--lan-ip` 时仅用于本机测试，开发板无法连接。

```sh
SENSOR="$HOME/.goffer/sensor"
DEVICE_ID='替换为本板编号'
LAN_IP='替换为电脑的局域网地址'
python3 tools/esp32/provision.py "$SENSOR" "$DEVICE_ID" --lan-ip "$LAN_IP"
docker compose -f "$SENSOR/compose.yaml" up -d
docker exec -i goffer-postgres psql -U postgres -d goffer -v ON_ERROR_STOP=1 < "$SENSOR/register.sql"
```

脚本拒绝覆盖已有目录。登记 SQL 遇到同编号时不修改现有记录，需核对 devices 中 status 为 1、device_type 为 MAX30102、firmware_version 为 goffer-ppg-1。把脚本打印的 `HARDWARE_SENSOR_DIRECTORY=...` 追加到后端 IDEA 环境变量并重启。该目录只给后端使用，勿将 CA 私钥、后端凭证或 Wi-Fi 配置放入仓库。叶证书有效期 365 天。密钥泄露或到期时，停用旧实例，在新目录重新签发并同步替换三端配置。

4. 在外部目录 `$SENSOR/board/settings.py` 查看该板随机生成的 `AP_PASSWORD`，它只用于连接配网热点。不要把日常 Wi-Fi 密码写入此文件。确认设备可访问 NTP 进行校时。以下命令会写入开发板并替换同名文件，最后重启。

```sh
mpremote mip install umqtt.simple
mpremote fs cp "$SENSOR/board/ca.der" "$SENSOR/board/device.pem" "$SENSOR/board/device.key" "$SENSOR/board/settings.py" tools/esp32/wifi_setup.py tools/esp32/main.py :
mpremote reset
```

## 通过手机配网

1. 电脑先加入目标网络，确认电脑的局域网 IPv4 和 Docker 的 8883 监听地址一致。使用支持密码的 2.4 GHz 固定 Wi-Fi 或个人热点，网络应允许设备间互访，并允许 NTP 校时。需要网页认证的网络未适配。
2. 首次上电，或者已保存的网络均无法连通 MQTT 时，连接 `Goffer-设备编号末六位`，输入 `AP_PASSWORD`。手机提示无法上网时保持连接，手动打开 [配网页](http://192.168.4.1/)。无设备接入时约 60 秒后关闭热点，有设备接入时最长约 3 分钟，随后重试已保存网络。
3. 选择「固定 Wi-Fi」或「手机热点」，填写该网络名称、密码及电脑当前 IP。名称最多 32 字节，密码 8 至 63 字节。页面只在设备热点的本地地址提供 HTTP 服务，请妥善保管热点密码。
4. 提交后配网热点关闭。如果由同一部手机提供个人热点，请立即重新开启个人热点，并确保电脑也重新加入。固件会先等待 15 秒再尝试连接。若地址变化，按下节调整。若热点隔离了客户端，请换用允许互访的网络。
5. 在电脑「硬件监测」页确认上线。每种网络仅保留一组，优先上次成功的配置。新配置通过 Wi-Fi、校时、双向 TLS 和 MQTT 订阅后才保存。失败时自动回退，旧配置仍可用。更新正常可用的网络时，可先暂时关闭旧网络或停用独立 MQTT 实例，待设备开启配网热点后恢复服务再提交。

网络密码保存在开发板本地的 `wifi.json`，可以通过板载文件系统读取。不要公开板载备份。转交设备前清除网络配置、临时文件与设备私钥。

### 电脑换了局域网 IP

用本版脚本生成的证书会校验固定服务名 `goffer-sensor.local`，TCP 仍连接表单中填写的 IP，无需 DNS 解析或为新 IP 重签证书。修改 `$SENSOR/compose.yaml` 中局域网端口映射的旧地址，保留回环映射。仅绑定当前可信网络的电脑 IP，避免使用全网卡监听。执行以下命令，再确认板端对应网络保存的地址也已更新。

```sh
docker compose -f "$SENSOR/compose.yaml" up -d
```

旧版配置若缺少 `AP_PASSWORD` 或服务证书不含上述名称，需按首次准备步骤在新目录签发并同步更新三端。建议给电脑保留固定局域网地址。

## 联调验收

- 回放仍走本机 1883。独立实例只映射 8883，管理台不映射。证书 CN 决定 MQTT 身份。设备只订阅 `goffer/{deviceId}/command`，只发布同前缀的 status、heartbeat、reply 和 ppg。后端权限相反。TLS 失败时检查时间、地址及证书，禁止降级到明文。
- 上电后先检查在线状态。空闲时传感器关闭，约每 5 秒发心跳。确认采集后，设备响应 START，按 25 Hz 上传红光与红外样本，每包 10 对。每次 MQTT 连接生成新的 sessionId，collectionId 对应当前占用。保持手指稳定至少 10 秒，检查波形、丢包与读数。无有效信号时应留空，血氧仅作未校准估算。
- 第二个用户不能抢占或读取数据。同一用户在新页面确认接管后，原页面停止，新任务重新积累信号。断开连接应收到 STOP。后端约每 4 秒重发当前指令，采集中超过 10 秒未收到新指令时设备退出采集并重连。拔电后应通过遗嘱或 30 秒心跳超时转为离线。
- 导出 CSV 核对设备编号及 REAL 来源。本阶段不写入面试。结束后用 `docker compose -f "$SENSOR/compose.yaml" down` 关闭独立实例，移除后端该环境变量并重启即可恢复仅回放模式。
