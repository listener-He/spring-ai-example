package cn.hehouhui.example.rag.service;

import org.springframework.data.redis.core.ReactiveRedisTemplate;
import org.springframework.data.redis.core.RedisTemplate;

import java.time.Duration;
import java.util.Map;

/**
 * RAG 缓存实现
 *
 * @author HeHui
 * @date 2025-08-15 15:55
 */
public class RagCacheService {

    private final RedisTemplate<String, Object> redisTemplate;
    private final ReactiveRedisTemplate<String, Object> reactiveRedisTemplate;

    public RagCacheService(RedisTemplate<String, Object> redisTemplate,
                           ReactiveRedisTemplate<String, Object> reactiveRedisTemplate) {
        this.redisTemplate = redisTemplate;
        this.reactiveRedisTemplate = reactiveRedisTemplate;
    }

    /**
     * 缓存向量搜索结果
     */
    public void cacheVectorSearchResult(String query, Object result, Duration ttl) {
        String key = "vector_search:" + query.hashCode();
        redisTemplate.opsForValue().set(key, result, ttl);
    }

    /**
     * 获取缓存的向量搜索结果
     */
    @SuppressWarnings("unchecked")
    public <T> T getCachedVectorSearchResult(String query, Class<T> type) {
        String key = "vector_search:" + query.hashCode();
        return (T) redisTemplate.opsForValue().get(key);
    }

    /**
     * 缓存会话记忆
     */
    public void cacheSessionMemory(String sessionId, Object memory, Duration ttl) {
        String key = "session_memory:" + sessionId;
        redisTemplate.opsForValue().set(key, memory, ttl);
    }

    /**
     * 获取缓存的会话记忆
     */
    @SuppressWarnings("unchecked")
    public <T> T getCachedSessionMemory(String sessionId, Class<T> type) {
        String key = "session_memory:" + sessionId;
        return (T) redisTemplate.opsForValue().get(key);
    }

    /**
     * 清除会话相关缓存
     */
    public void clearSessionCache(String sessionId) {
        String pattern = "*session*" + sessionId + "*";
        var keys = redisTemplate.keys(pattern);
        if (keys != null && !keys.isEmpty()) {
            redisTemplate.delete(keys);
        }
    }

    /**
     * 预热缓存
     */
    public void warmupCache(Map<String, Object> cacheData) {
        cacheData.forEach((key, value) -> {
            redisTemplate.opsForValue().set(key, value, Duration.ofHours(1));
        });
    }
}
