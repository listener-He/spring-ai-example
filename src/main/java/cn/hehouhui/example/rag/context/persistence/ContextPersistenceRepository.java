package cn.hehouhui.example.rag.context.persistence;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 上下文持久化存储统一接口
 * 提供不同类型上下文数据的CRUD操作抽象
 * 
 * @author HeHui
 * @date 2025-01-15
 */
public interface ContextPersistenceRepository<T> {
    
    /**
     * 保存上下文数据
     * @param key 存储键
     * @param data 上下文数据
     * @param ttl 生存时间（秒），null表示永久存储
     * @return 是否保存成功
     */
    boolean save(String key, T data, Integer ttl);
    
    /**
     * 根据键获取上下文数据
     * @param key 存储键
     * @return 上下文数据
     */
    Optional<T> findByKey(String key);
    
    /**
     * 根据用户ID获取相关上下文数据
     * @param userId 用户ID
     * @param limit 返回数量限制
     * @return 上下文数据列表
     */
    List<T> findByUserId(String userId, int limit);
    
    /**
     * 根据对话ID获取相关上下文数据
     * @param conversationId 对话ID
     * @param limit 返回数量限制
     * @return 上下文数据列表
     */
    List<T> findByConversationId(String conversationId, int limit);
    
    /**
     * 根据时间范围查询上下文数据
     * @param userId 用户ID
     * @param startTime 开始时间
     * @param endTime 结束时间
     * @param limit 返回数量限制
     * @return 上下文数据列表
     */
    List<T> findByTimeRange(String userId, LocalDateTime startTime, LocalDateTime endTime, int limit);
    
    /**
     * 根据条件查询上下文数据
     * @param conditions 查询条件
     * @param limit 返回数量限制
     * @return 上下文数据列表
     */
    List<T> findByConditions(Map<String, Object> conditions, int limit);
    
    /**
     * 更新上下文数据
     * @param key 存储键
     * @param data 更新的数据
     * @return 是否更新成功
     */
    boolean update(String key, T data);
    
    /**
     * 删除上下文数据
     * @param key 存储键
     * @return 是否删除成功
     */
    boolean delete(String key);
    
    /**
     * 批量删除过期数据
     * @param beforeTime 删除此时间之前的数据
     * @return 删除的数据条数
     */
    long deleteExpiredData(LocalDateTime beforeTime);
    
    /**
     * 检查键是否存在
     * @param key 存储键
     * @return 是否存在
     */
    boolean exists(String key);
    
    /**
     * 获取存储统计信息
     * @return 统计信息
     */
    StorageStats getStats();
    
    /**
     * 存储统计信息
     */
    class StorageStats {
        private long totalCount;
        private long totalSize;
        private double avgResponseTime;
        private double hitRate;
        
        public StorageStats(long totalCount, long totalSize, double avgResponseTime, double hitRate) {
            this.totalCount = totalCount;
            this.totalSize = totalSize;
            this.avgResponseTime = avgResponseTime;
            this.hitRate = hitRate;
        }
        
        // Getters
        public long getTotalCount() { return totalCount; }
        public long getTotalSize() { return totalSize; }
        public double getAvgResponseTime() { return avgResponseTime; }
        public double getHitRate() { return hitRate; }
    }
}

/**
 * 向量存储专用接口
 * 扩展基础存储接口，支持向量相似性检索
 */
interface VectorPersistenceRepository<T> extends ContextPersistenceRepository<T> {
    
    /**
     * 向量相似性搜索
     * @param queryVector 查询向量
     * @param topK 返回最相似的K个结果
     * @param threshold 相似度阈值
     * @return 相似性搜索结果
     */
    List<VectorSearchResult<T>> similaritySearch(float[] queryVector, int topK, double threshold);
    
    /**
     * 混合搜索（向量+关键词）
     * @param queryVector 查询向量
     * @param keywords 关键词
     * @param topK 返回最相似的K个结果
     * @param vectorWeight 向量权重（0-1）
     * @return 混合搜索结果
     */
    List<VectorSearchResult<T>> hybridSearch(float[] queryVector, List<String> keywords, int topK, double vectorWeight);
    
    /**
     * 向量搜索结果
     */
    class VectorSearchResult<T> {
        private T data;
        private double score;
        private String id;
        
        public VectorSearchResult(T data, double score, String id) {
            this.data = data;
            this.score = score;
            this.id = id;
        }
        
        // Getters
        public T getData() { return data; }
        public double getScore() { return score; }
        public String getId() { return id; }
    }
}

/**
 * 时序数据存储专用接口
 * 扩展基础存储接口，支持时序数据的高效查询
 */
interface TimeSeriesPersistenceRepository<T> extends ContextPersistenceRepository<T> {
    
    /**
     * 按时间窗口聚合查询
     * @param userId 用户ID
     * @param startTime 开始时间
     * @param endTime 结束时间
     * @param windowSize 时间窗口大小（分钟）
     * @return 聚合结果
     */
    List<TimeWindowResult<T>> aggregateByTimeWindow(String userId, LocalDateTime startTime, LocalDateTime endTime, int windowSize);
    
    /**
     * 获取最近的N条记录
     * @param userId 用户ID
     * @param conversationId 对话ID（可选）
     * @param limit 数量限制
     * @return 最近的记录
     */
    List<T> findRecent(String userId, String conversationId, int limit);
    
    /**
     * 时间窗口聚合结果
     */
    class TimeWindowResult<T> {
        private LocalDateTime windowStart;
        private LocalDateTime windowEnd;
        private List<T> data;
        private long count;
        
        public TimeWindowResult(LocalDateTime windowStart, LocalDateTime windowEnd, List<T> data, long count) {
            this.windowStart = windowStart;
            this.windowEnd = windowEnd;
            this.data = data;
            this.count = count;
        }
        
        // Getters
        public LocalDateTime getWindowStart() { return windowStart; }
        public LocalDateTime getWindowEnd() { return windowEnd; }
        public List<T> getData() { return data; }
        public long getCount() { return count; }
    }
}