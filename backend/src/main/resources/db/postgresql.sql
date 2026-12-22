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

INSERT INTO devices (device_id, device_name, device_type)
VALUES ('replay-001', 'MAX30102 本机回放', 'REPLAY')
ON CONFLICT (device_id) DO NOTHING;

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
    CONSTRAINT uk_sessions_device_owner UNIQUE (session_id, user_id, device_id),
    monitor_source varchar(8) CHECK (monitor_source IN ('REAL', 'REPLAY')),
    interview_start_time timestamptz(3),
    interview_end_time timestamptz(3),
    CONSTRAINT ck_interview_time CHECK (interview_end_time >= interview_start_time),
    CONSTRAINT ck_monitor_device CHECK ((device_id IS NULL) = (monitor_source IS NULL)),
    CONSTRAINT uk_sessions_source UNIQUE (session_id, user_id, monitor_source)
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
    min_blood_oxygen numeric(5,2),
    monitor_source varchar(8),
    psychology_status smallint NOT NULL DEFAULT 0 CHECK (psychology_status BETWEEN 0 AND 4),
    psychology_result jsonb CHECK (jsonb_typeof(psychology_result) = 'object'),
    CONSTRAINT ck_psychology_result CHECK (psychology_status <> 2 OR psychology_result IS NOT NULL),
    CONSTRAINT fk_score_source FOREIGN KEY (session_id, user_id, monitor_source)
        REFERENCES sessions (session_id, user_id, monitor_source)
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
        REFERENCES sessions (session_id, user_id, device_id),
    monitor_source varchar(8) NOT NULL,
    CONSTRAINT fk_vital_source FOREIGN KEY (session_id, user_id, monitor_source)
        REFERENCES sessions (session_id, user_id, monitor_source)
);

COMMENT ON COLUMN vital_signs.collection_id IS '一次采集任务的唯一标识，重新开始采集时重新分配';
COMMENT ON COLUMN vital_signs.sequence_no IS '采集任务内的测量结果序号，从 1 开始';
COMMENT ON COLUMN vital_signs.signal_quality IS '0 无效，1 较差，2 良好，NULL 未评估';

CREATE UNIQUE INDEX uk_vital_signs_collection_sequence ON vital_signs (collection_id, sequence_no);
CREATE INDEX idx_vital_signs_session_time ON vital_signs (session_id, measurement_time);
CREATE INDEX idx_vital_signs_user_time ON vital_signs (user_id, measurement_time);

CREATE TABLE knowledge_documents (
    document_id bigint PRIMARY KEY,
    document_group_id bigint NOT NULL,
    version integer NOT NULL CHECK (version > 0),
    document_name varchar(255) NOT NULL,
    file_type varchar(10) NOT NULL DEFAULT 'md' CHECK (file_type = 'md'),
    file_size bigint NOT NULL CHECK (file_size >= 0),
    file_hash varchar(64) NOT NULL,
    file_path text NOT NULL,
    category varchar(255) COLLATE goffer_ci NOT NULL,
    job_direction smallint NOT NULL CHECK (job_direction IN (0, 1, 2)),
    chunk_strategy varchar(32) NOT NULL,
    chunk_config jsonb NOT NULL DEFAULT '{}' CHECK (jsonb_typeof(chunk_config) = 'object'),
    chunk_count integer NOT NULL DEFAULT 0 CHECK (chunk_count >= 0),
    embedding_model varchar(255) NOT NULL,
    embedding_dimension integer CHECK (embedding_dimension > 0),
    status smallint NOT NULL DEFAULT 0 CHECK (status BETWEEN 0 AND 3),
    is_active boolean NOT NULL DEFAULT false,
    is_deleted boolean NOT NULL DEFAULT false,
    create_time timestamp(0) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time timestamp(0) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_documents_version UNIQUE (document_group_id, version),
    CONSTRAINT ck_documents_active CHECK (NOT is_active OR
        (NOT is_deleted AND status = 2 AND embedding_dimension IS NOT NULL))
);

CREATE UNIQUE INDEX uk_documents_active ON knowledge_documents (document_group_id) WHERE is_active;
CREATE INDEX idx_documents_hash ON knowledge_documents (file_hash) WHERE NOT is_deleted;

CREATE TABLE knowledge_import_tasks (
    task_id bigint PRIMARY KEY,
    document_id bigint NOT NULL REFERENCES knowledge_documents (document_id),
    task_type smallint NOT NULL CHECK (task_type BETWEEN 0 AND 2),
    status smallint NOT NULL DEFAULT 0 CHECK (status BETWEEN 0 AND 5),
    total_count integer NOT NULL DEFAULT 0 CHECK (total_count >= 0),
    success_count integer NOT NULL DEFAULT 0 CHECK (success_count >= 0),
    failed_count integer NOT NULL DEFAULT 0 CHECK (failed_count >= 0),
    error_message text,
    start_time timestamp(0),
    finish_time timestamp(0),
    create_time timestamp(0) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time timestamp(0) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_import_progress CHECK (success_count + failed_count <= total_count),
    CONSTRAINT ck_import_complete CHECK (status <> 2 OR success_count = total_count),
    CONSTRAINT ck_import_times CHECK (finish_time >= start_time)
);

CREATE UNIQUE INDEX uk_import_pending ON knowledge_import_tasks (document_id) WHERE status IN (0, 1);
CREATE INDEX idx_import_document_time ON knowledge_import_tasks (document_id, create_time DESC);

-- 向量由后续知识库导入生成，不预设模型维度。
CREATE TABLE interview_knowledge (
    knowledge_id bigint PRIMARY KEY,
    category varchar(255) COLLATE goffer_ci NOT NULL,
    sub_category varchar(255) COLLATE goffer_ci NOT NULL,
    chunk_title text COLLATE goffer_ci NOT NULL,
    chunk_content text COLLATE goffer_ci NOT NULL,
    create_time timestamp(0) NOT NULL,
    embedding vector,
    document_id bigint REFERENCES knowledge_documents (document_id),
    chunk_index integer CHECK (chunk_index >= 0),
    chunk_hash varchar(64),
    character_count integer CHECK (character_count >= 0),
    embedding_status smallint NOT NULL DEFAULT 0 CHECK (embedding_status IN (0, 1, 2)),
    error_message text,
    update_time timestamp(0) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_knowledge_chunk UNIQUE (document_id, chunk_index),
    CONSTRAINT ck_knowledge_metadata CHECK (
        num_nonnulls(document_id, chunk_index, chunk_hash, character_count) IN (0, 4)),
    CONSTRAINT ck_knowledge_ready CHECK (embedding_status <> 1 OR embedding IS NOT NULL)
);

CREATE INDEX idx_knowledge_chunk_hash ON interview_knowledge (chunk_hash);

COMMENT ON TABLE knowledge_documents IS '知识文档版本，同组最多一个已发布版本';
COMMENT ON COLUMN knowledge_documents.file_path IS 'MinIO 私有桶中的对象键';
COMMENT ON COLUMN knowledge_documents.job_direction IS '0 显式通用，1 后端，2 前端';
COMMENT ON COLUMN knowledge_documents.status IS '0 草稿，1 处理中，2 就绪，3 失败';
COMMENT ON TABLE knowledge_import_tasks IS '文档版本的异步处理任务';
COMMENT ON COLUMN knowledge_import_tasks.task_type IS '0 导入，1 重新切分，2 重新向量化';
COMMENT ON COLUMN knowledge_import_tasks.status IS '0 等待，1 执行中，2 完成，3 部分失败，4 失败，5 取消';
COMMENT ON TABLE interview_knowledge IS '知识切片及 pgvector 向量';
COMMENT ON COLUMN interview_knowledge.document_id IS '文档版本，原一次性导入的无来源切片保留空值';
COMMENT ON COLUMN interview_knowledge.chunk_index IS '版本内切片序号，从 0 开始';
COMMENT ON COLUMN interview_knowledge.embedding_status IS '0 待处理，1 成功，2 失败';
COMMENT ON COLUMN sessions.monitor_source IS 'REAL 实体，REPLAY 回放，NULL 未关联监测设备';
COMMENT ON COLUMN vital_signs.monitor_source IS '与所属面试一致的监测来源';
COMMENT ON COLUMN scores.monitor_source IS '生理统计来源，未监测为空';
COMMENT ON COLUMN scores.psychology_status IS '0 未生成，1 生成中，2 成功，3 失败，4 自述不足';
COMMENT ON COLUMN scores.psychology_result IS '独立于专业评分的结构化心理回顾';
