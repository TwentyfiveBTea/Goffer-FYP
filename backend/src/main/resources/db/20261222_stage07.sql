/*
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/22
 * @Description: 登记本机回放设备，保留已有设备的启停配置
 */
INSERT INTO devices (device_id, device_name, device_type)
VALUES ('replay-001', 'MAX30102 本机回放', 'REPLAY')
ON CONFLICT (device_id) DO NOTHING;
