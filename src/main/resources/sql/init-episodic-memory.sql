-- PostgreSQL 情节记忆数据库初始化脚本
-- 创建情节记忆存储表和相关索引
-- 支持时间分区和高效查询

-- 创建数据库（如果不存在）
-- CREATE DATABASE IF NOT EXISTS rag_context;
-- USE rag_context;

-- 创建情节记忆主表
CREATE TABLE IF NOT EXISTS episodic_memory (
    id VARCHAR(255) PRIMARY KEY,
    user_id VARCHAR(100) NOT NULL,
    conversation_id VARCHAR(100),
    episode_type VARCHAR(50) NOT NULL DEFAULT 'conversation',
    content TEXT NOT NULL,
    metadata JSONB,
    created_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_access_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    access_count INTEGER DEFAULT 0,
    importance_score DECIMAL(3,2) DEFAULT 0.50,
    updated_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- 创建索引以提高查询性能
CREATE INDEX IF NOT EXISTS idx_episodic_user_id ON episodic_memory(user_id);
CREATE INDEX IF NOT EXISTS idx_episodic_conversation_id ON episodic_memory(conversation_id);
CREATE INDEX IF NOT EXISTS idx_episodic_created_time ON episodic_memory(created_time);
CREATE INDEX IF NOT EXISTS idx_episodic_episode_type ON episodic_memory(episode_type);
CREATE INDEX IF NOT EXISTS idx_episodic_importance_score ON episodic_memory(importance_score);
CREATE INDEX IF NOT EXISTS idx_episodic_last_access_time ON episodic_memory(last_access_time);

-- 创建复合索引
CREATE INDEX IF NOT EXISTS idx_episodic_user_time ON episodic_memory(user_id, created_time DESC);
CREATE INDEX IF NOT EXISTS idx_episodic_conversation_time ON episodic_memory(conversation_id, created_time DESC);
CREATE INDEX IF NOT EXISTS idx_episodic_user_importance ON episodic_memory(user_id, importance_score DESC);

-- 创建全文搜索索引（PostgreSQL特有）
CREATE INDEX IF NOT EXISTS idx_episodic_content_gin ON episodic_memory USING gin(to_tsvector('english', content));

-- 创建JSONB索引用于元数据查询
CREATE INDEX IF NOT EXISTS idx_episodic_metadata_gin ON episodic_memory USING gin(metadata);

-- 创建更新时间触发器函数
CREATE OR REPLACE FUNCTION update_updated_time_column()
RETURNS TRIGGER AS $$
BEGIN
    NEW.updated_time = CURRENT_TIMESTAMP;
    RETURN NEW;
END;
$$ language 'plpgsql';

-- 创建触发器
DROP TRIGGER IF EXISTS update_episodic_memory_updated_time ON episodic_memory;
CREATE TRIGGER update_episodic_memory_updated_time
    BEFORE UPDATE ON episodic_memory
    FOR EACH ROW
    EXECUTE FUNCTION update_updated_time_column();

-- 创建分区表（按月分区）
-- 注意：这需要PostgreSQL 10+版本支持
-- 如果需要分区，可以取消注释以下代码

/*
-- 创建分区主表
CREATE TABLE IF NOT EXISTS episodic_memory_partitioned (
    id VARCHAR(255),
    user_id VARCHAR(100) NOT NULL,
    conversation_id VARCHAR(100),
    episode_type VARCHAR(50) NOT NULL DEFAULT 'conversation',
    content TEXT NOT NULL,
    metadata JSONB,
    created_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_access_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    access_count INTEGER DEFAULT 0,
    importance_score DECIMAL(3,2) DEFAULT 0.50,
    updated_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id, created_time)
) PARTITION BY RANGE (created_time);

-- 创建当前月份分区
CREATE TABLE IF NOT EXISTS episodic_memory_y2025m01 PARTITION OF episodic_memory_partitioned
    FOR VALUES FROM ('2025-01-01') TO ('2025-02-01');

CREATE TABLE IF NOT EXISTS episodic_memory_y2025m02 PARTITION OF episodic_memory_partitioned
    FOR VALUES FROM ('2025-02-01') TO ('2025-03-01');

CREATE TABLE IF NOT EXISTS episodic_memory_y2025m03 PARTITION OF episodic_memory_partitioned
    FOR VALUES FROM ('2025-03-01') TO ('2025-04-01');
*/

-- 创建清理过期数据的函数
CREATE OR REPLACE FUNCTION cleanup_expired_episodic_memory(retention_days INTEGER DEFAULT 90)
RETURNS INTEGER AS $$
DECLARE
    deleted_count INTEGER;
BEGIN
    DELETE FROM episodic_memory 
    WHERE created_time < CURRENT_TIMESTAMP - INTERVAL '1 day' * retention_days;
    
    GET DIAGNOSTICS deleted_count = ROW_COUNT;
    
    RETURN deleted_count;
END;
$$ LANGUAGE plpgsql;

-- 创建统计信息视图
CREATE OR REPLACE VIEW episodic_memory_stats AS
SELECT 
    COUNT(*) as total_count,
    AVG(importance_score) as avg_importance_score,
    MAX(created_time) as latest_record,
    MIN(created_time) as oldest_record,
    COUNT(DISTINCT user_id) as unique_users,
    COUNT(DISTINCT conversation_id) as unique_conversations,
    AVG(access_count) as avg_access_count
FROM episodic_memory;

-- 插入示例数据（可选）
/*
INSERT INTO episodic_memory (id, user_id, conversation_id, episode_type, content, metadata, importance_score) VALUES
('ep_001', 'user_123', 'conv_001', 'conversation', '用户询问关于机器学习的基础知识', '{"topic": "machine_learning", "sentiment": "neutral"}', 0.75),
('ep_002', 'user_123', 'conv_001', 'conversation', '系统回答了机器学习的定义和应用场景', '{"topic": "machine_learning", "response_type": "educational"}', 0.80),
('ep_003', 'user_456', 'conv_002', 'conversation', '用户分享了项目开发经验', '{"topic": "project_management", "sentiment": "positive"}', 0.85);
*/

-- 创建性能监控视图
CREATE OR REPLACE VIEW episodic_memory_performance AS
SELECT 
    schemaname,
    tablename,
    attname,
    n_distinct,
    correlation
FROM pg_stats 
WHERE tablename = 'episodic_memory';

COMMIT;