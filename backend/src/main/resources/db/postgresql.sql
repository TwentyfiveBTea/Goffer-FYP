/*
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/19
 * @Description: 初始化 PostgreSQL 18 业务表和 pgvector 知识库
 */

CREATE EXTENSION IF NOT EXISTS vector;

-- 延续原库英文大小写、重音不敏感的比较行为，包含会话标题 LIKE 查询。
CREATE COLLATION goffer_ci (provider = icu, locale = 'und-u-ks-level1', deterministic = false);

CREATE TABLE users (
    user_id varchar(255) COLLATE goffer_ci PRIMARY KEY,
    user_name varchar(255) COLLATE goffer_ci NOT NULL,
    email varchar(255) COLLATE goffer_ci NOT NULL,
    avatar varchar(255) COLLATE goffer_ci NOT NULL
);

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

CREATE TABLE sessions (
    session_id bigint PRIMARY KEY,
    user_id varchar(255) COLLATE goffer_ci NOT NULL,
    title varchar(255) COLLATE goffer_ci NOT NULL,
    mode smallint NOT NULL,
    is_deleted smallint NOT NULL,
    status smallint NOT NULL,
    last_compress text COLLATE goffer_ci,
    last_compressed_message_id bigint,
    create_time timestamp(0) NOT NULL,
    update_time timestamp(0) NOT NULL,
    device_id varchar(50) COLLATE "C" REFERENCES devices (device_id),
    CONSTRAINT uk_sessions_device_owner UNIQUE (session_id, user_id, device_id)
);

CREATE TABLE messages (
    message_id bigint PRIMARY KEY,
    session_id bigint NOT NULL,
    role varchar(255) COLLATE goffer_ci NOT NULL,
    content text COLLATE goffer_ci NOT NULL,
    create_time timestamp(0) NOT NULL
);

CREATE TABLE scores (
    score_id varchar(255) COLLATE goffer_ci PRIMARY KEY,
    user_id varchar(255) COLLATE goffer_ci NOT NULL,
    session_id bigint NOT NULL,
    total_score integer NOT NULL,
    score jsonb NOT NULL,
    evaluation text COLLATE goffer_ci NOT NULL,
    advantages text COLLATE goffer_ci NOT NULL,
    disadvantages text COLLATE goffer_ci NOT NULL,
    suggestion text COLLATE goffer_ci NOT NULL,
    avg_heart_rate numeric(5,2),
    avg_blood_oxygen numeric(5,2),
    create_time timestamp(0) NOT NULL,
    max_heart_rate integer,
    min_heart_rate integer,
    max_blood_oxygen numeric(5,2),
    min_blood_oxygen numeric(5,2)
);

CREATE TABLE vital_signs (
    vital_signs_id bigint PRIMARY KEY,
    user_id varchar(255) COLLATE goffer_ci NOT NULL,
    session_id bigint NOT NULL,
    heart_rate integer,
    blood_oxygen numeric(5,2),
    measurement_time timestamptz(3) NOT NULL,
    device_id varchar(50) COLLATE "C" NOT NULL,
    create_time timestamp(0) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    collection_id uuid NOT NULL,
    sequence_no bigint NOT NULL,
    signal_quality smallint,
    CONSTRAINT ck_vital_signs_sequence CHECK (sequence_no > 0),
    CONSTRAINT ck_vital_signs_heart_rate CHECK (heart_rate > 0),
    CONSTRAINT ck_vital_signs_blood_oxygen CHECK (blood_oxygen BETWEEN 0 AND 100),
    CONSTRAINT ck_vital_signs_quality CHECK (signal_quality IN (0, 1, 2)),
    CONSTRAINT fk_vital_signs_session FOREIGN KEY (session_id, user_id, device_id)
        REFERENCES sessions (session_id, user_id, device_id)
);

COMMENT ON COLUMN vital_signs.collection_id IS '一次采集任务的唯一标识，重新开始采集时重新分配';
COMMENT ON COLUMN vital_signs.sequence_no IS '采集任务内的测量结果序号，从 1 开始';
COMMENT ON COLUMN vital_signs.signal_quality IS '0 无效，1 较差，2 良好，NULL 未评估';

CREATE UNIQUE INDEX uk_vital_signs_collection_sequence ON vital_signs (collection_id, sequence_no);
CREATE INDEX idx_vital_signs_session_time ON vital_signs (session_id, measurement_time);
CREATE INDEX idx_vital_signs_user_time ON vital_signs (user_id, measurement_time);

-- 向量由后续知识库导入生成，不预设模型维度。
CREATE TABLE interview_knowledge (
    knowledge_id bigint PRIMARY KEY,
    category varchar(255) COLLATE goffer_ci NOT NULL,
    sub_category varchar(255) COLLATE goffer_ci NOT NULL,
    chunk_title text COLLATE goffer_ci NOT NULL,
    chunk_content text COLLATE goffer_ci NOT NULL,
    create_time timestamp(0) NOT NULL,
    embedding vector
);
