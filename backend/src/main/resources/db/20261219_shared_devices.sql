/*
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/19
 * @Description: 为现有 PostgreSQL 业务库增加共享设备与面试生理监测
 */

BEGIN;
SET LOCAL lock_timeout = '5s';

-- 旧记录缺少采集任务和序号，禁止猜测归属。
LOCK TABLE vital_signs IN ACCESS EXCLUSIVE MODE;
DO $$
BEGIN
    IF EXISTS (SELECT FROM vital_signs) THEN
        RAISE EXCEPTION '监测表已有数据，请先制定历史采集任务的回填方案';
    END IF;
END $$;

-- 设备编号与 MQTT 标识一致，区分大小写。在线与占用状态由 Redis 管理。
CREATE TABLE devices (
    device_id varchar(50) COLLATE "C" PRIMARY KEY,
    device_name varchar(100) NOT NULL,
    device_type varchar(50) NOT NULL,
    firmware_version varchar(50),
    status smallint NOT NULL DEFAULT 1 CHECK (status IN (0, 1)),
    last_online_time timestamp(0),
    create_time timestamp(0) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time timestamp(0) NOT NULL DEFAULT CURRENT_TIMESTAMP
);

COMMENT ON COLUMN devices.status IS '管理状态，0 禁用，1 启用';
COMMENT ON COLUMN devices.device_type IS '设备类型，回放设备使用 REPLAY';

ALTER TABLE sessions
    ADD COLUMN device_id varchar(50) COLLATE "C" REFERENCES devices (device_id),
    ADD CONSTRAINT uk_sessions_device_owner UNIQUE (session_id, user_id, device_id);

ALTER TABLE scores
    ALTER COLUMN avg_heart_rate TYPE numeric(5,2),
    ALTER COLUMN avg_blood_oxygen TYPE numeric(5,2),
    ADD COLUMN max_heart_rate integer,
    ADD COLUMN min_heart_rate integer,
    ADD COLUMN max_blood_oxygen numeric(5,2),
    ADD COLUMN min_blood_oxygen numeric(5,2);

ALTER TABLE vital_signs
    ALTER COLUMN user_id TYPE varchar(255) COLLATE goffer_ci,
    ALTER COLUMN session_id SET NOT NULL,
    ALTER COLUMN heart_rate DROP NOT NULL,
    ALTER COLUMN blood_oxygen DROP NOT NULL,
    ALTER COLUMN blood_oxygen TYPE numeric(5,2),
    ALTER COLUMN measurement_time TYPE timestamptz(3) USING measurement_time AT TIME ZONE 'Asia/Shanghai',
    ALTER COLUMN device_id TYPE varchar(50) COLLATE "C",
    ALTER COLUMN device_id SET NOT NULL,
    ADD COLUMN collection_id uuid NOT NULL,
    ADD COLUMN sequence_no bigint NOT NULL,
    ADD COLUMN signal_quality smallint,
    ADD CONSTRAINT ck_vital_signs_sequence CHECK (sequence_no > 0),
    ADD CONSTRAINT ck_vital_signs_heart_rate CHECK (heart_rate > 0),
    ADD CONSTRAINT ck_vital_signs_blood_oxygen CHECK (blood_oxygen BETWEEN 0 AND 100),
    ADD CONSTRAINT ck_vital_signs_quality CHECK (signal_quality IN (0, 1, 2)),
    ADD CONSTRAINT fk_vital_signs_session FOREIGN KEY (session_id, user_id, device_id)
        REFERENCES sessions (session_id, user_id, device_id);

COMMENT ON COLUMN vital_signs.collection_id IS '一次采集任务的唯一标识，重新开始采集时重新分配';
COMMENT ON COLUMN vital_signs.sequence_no IS '采集任务内的测量结果序号，从 1 开始';
COMMENT ON COLUMN vital_signs.signal_quality IS '0 无效，1 较差，2 良好，NULL 未评估';

CREATE UNIQUE INDEX uk_vital_signs_collection_sequence ON vital_signs (collection_id, sequence_no);
CREATE INDEX idx_vital_signs_session_time ON vital_signs (session_id, measurement_time);
CREATE INDEX idx_vital_signs_user_time ON vital_signs (user_id, measurement_time);

COMMIT;
