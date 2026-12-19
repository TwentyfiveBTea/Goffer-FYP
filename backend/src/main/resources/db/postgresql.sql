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
    update_time timestamp(0) NOT NULL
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
    avg_heart_rate integer,
    avg_blood_oxygen integer,
    create_time timestamp(0) NOT NULL
);

CREATE TABLE vital_signs (
    vital_signs_id bigint PRIMARY KEY,
    user_id varchar(50) COLLATE goffer_ci NOT NULL,
    session_id bigint,
    heart_rate integer NOT NULL,
    blood_oxygen integer NOT NULL,
    measurement_time timestamp(0) NOT NULL,
    device_id varchar(50) COLLATE goffer_ci,
    create_time timestamp(0) NOT NULL DEFAULT CURRENT_TIMESTAMP
);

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
