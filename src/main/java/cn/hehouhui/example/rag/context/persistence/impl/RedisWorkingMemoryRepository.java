package cn.hehouhui.example.rag.context.persistence.impl;

import cn.hehouhui.example.rag.context.persistence.ContextPersistenceRepository;
import cn.hehouhui.example.rag.context.persistence.PersistenceConfiguration;
import cn.hehouhui.example.rag.context.persistence.model.WorkingMemoryData;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * Redis实现的工作记忆持久化存储
 * 特点：高频访问、短期存储、快速读写
 * 
 * @author HeHui
 * @date 2025-01-15
 */
@Repository
public class RedisWorkingMemoryRepository implements ContextPersistenceRepository<WorkingMemoryData> {
    
    private static final Logger logger = LoggerFactory.getLogger(RedisWorkingMemoryRepository.class);
    
    private final RedisTemplate<String, String> redisTemplate;
    private final ObjectMapper objectMapper;
    private final PersistenceConfiguration.WorkingMemoryConfig config;
    
    public RedisWorkingMemoryRepository(RedisTemplate<String, String> redisTemplate,
                                      ObjectMapper objectMapper,
                                      PersistenceConfiguration persistenceConfig) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
        this.config = persistenceConfig.getWorkingMemory();
    }
    
    @Override
    public boolean save(String key, WorkingMemoryData data, Integer ttl) {
        try {
            String fullKey = buildKey(key);
            String jsonData = objectMapper.writeValueAsString(data);
            
            if (ttl != null && ttl > 0) {
                redisTemplate.opsForValue().set(fullKey, jsonData, ttl, TimeUnit.SECONDS);
            } else {
                redisTemplate.opsForValue().set(fullKey, jsonData, config.getTtlSeconds(), TimeUnit.SECONDS);
            }
            
            // 添加到用户索引
            addToUserIndex(data.getUserId(), fullKey);
            
            logger.debug("Saved working memory data with key: {}", fullKey);
            return true;
        } catch (JsonProcessingException e) {
            logger.error("Failed to serialize working memory data for key: {}", key, e);
            return false;
        } catch (Exception e) {
            logger.error("Failed to save working memory data for key: {}", key, e);
            return false;
        }
    }
    
    @Override
    public Optional<WorkingMemoryData> findByKey(String key) {
        try {
            String fullKey = buildKey(key);
            String jsonData = redisTemplate.opsForValue().get(fullKey);
            
            if (jsonData == null) {
                return Optional.empty();
            }
            
            WorkingMemoryData data = objectMapper.readValue(jsonData, WorkingMemoryData.class);
            logger.debug("Found working memory data with key: {}", fullKey);
            return Optional.of(data);
        } catch (JsonProcessingException e) {
            logger.error("Failed to deserialize working memory data for key: {}", key, e);
            return Optional.empty();
        } catch (Exception e) {
            logger.error("Failed to find working memory data for key: {}", key, e);
            return Optional.empty();
        }
    }
    
    @Override
    public List<WorkingMemoryData> findByUserId(String userId, int limit) {
        try {
            String userIndexKey = buildUserIndexKey(userId);
            Set<String> keys = redisTemplate.opsForSet().members(userIndexKey);
            
            if (keys == null || keys.isEmpty()) {
                return Collections.emptyList();
            }
            
            List<String> jsonDataList = redisTemplate.opsForValue().multiGet(new ArrayList<>(keys));
            
            return jsonDataList.stream()
                    .filter(Objects::nonNull)
                    .map(this::deserializeData)
                    .filter(Objects::nonNull)
                    .sorted((a, b) -> b.getLastAccessTime().compareTo(a.getLastAccessTime()))
                    .limit(limit)
                    .collect(Collectors.toList());
        } catch (Exception e) {
            logger.error("Failed to find working memory data for userId: {}", userId, e);
            return Collections.emptyList();
        }
    }
    
    @Override
    public List<WorkingMemoryData> findByConversationId(String conversationId, int limit) {
        try {
            String pattern = buildKey("*:" + conversationId + "*");
            Set<String> keys = redisTemplate.keys(pattern);
            
            if (keys == null || keys.isEmpty()) {
                return Collections.emptyList();
            }
            
            List<String> jsonDataList = redisTemplate.opsForValue().multiGet(new ArrayList<>(keys));
            
            return jsonDataList.stream()
                    .filter(Objects::nonNull)
                    .map(this::deserializeData)
                    .filter(Objects::nonNull)
                    .filter(data -> conversationId.equals(data.getConversationId()))
                    .sorted((a, b) -> b.getLastAccessTime().compareTo(a.getLastAccessTime()))
                    .limit(limit)
                    .collect(Collectors.toList());
        } catch (Exception e) {
            logger.error("Failed to find working memory data for conversationId: {}", conversationId, e);
            return Collections.emptyList();
        }
    }
    
    @Override
    public List<WorkingMemoryData> findByTimeRange(String userId, LocalDateTime startTime, LocalDateTime endTime, int limit) {
        List<WorkingMemoryData> userMemories = findByUserId(userId, Integer.MAX_VALUE);
        
        return userMemories.stream()
                .filter(data -> {
                    LocalDateTime accessTime = data.getLastAccessTime();
                    return accessTime.isAfter(startTime) && accessTime.isBefore(endTime);
                })
                .sorted((a, b) -> b.getLastAccessTime().compareTo(a.getLastAccessTime()))
                .limit(limit)
                .collect(Collectors.toList());
    }
    
    @Override
    public List<WorkingMemoryData> findByConditions(Map<String, Object> conditions, int limit) {
        String userId = (String) conditions.get("userId");
        if (userId == null) {
            return Collections.emptyList();
        }
        
        List<WorkingMemoryData> userMemories = findByUserId(userId, Integer.MAX_VALUE);
        
        return userMemories.stream()
                .filter(data -> matchesConditions(data, conditions))
                .limit(limit)
                .collect(Collectors.toList());
    }
    
    @Override
    public boolean update(String key, WorkingMemoryData data) {
        // 更新访问时间
        data.setLastAccessTime(LocalDateTime.now());
        return save(key, data, null);
    }
    
    @Override
    public boolean delete(String key) {
        try {
            String fullKey = buildKey(key);
            
            // 先获取数据以便从用户索引中移除
            Optional<WorkingMemoryData> dataOpt = findByKey(key);
            if (dataOpt.isPresent()) {
                removeFromUserIndex(dataOpt.get().getUserId(), fullKey);
            }
            
            Boolean deleted = redisTemplate.delete(fullKey);
            logger.debug("Deleted working memory data with key: {}, result: {}", fullKey, deleted);
            return Boolean.TRUE.equals(deleted);
        } catch (Exception e) {
            logger.error("Failed to delete working memory data for key: {}", key, e);
            return false;
        }
    }
    
    @Override
    public long deleteExpiredData(LocalDateTime beforeTime) {
        // Redis的TTL机制会自动清理过期数据，这里主要清理用户索引
        try {
            String pattern = buildUserIndexKey("*");
            Set<String> userIndexKeys = redisTemplate.keys(pattern);
            
            long deletedCount = 0;
            if (userIndexKeys != null) {
                for (String userIndexKey : userIndexKeys) {
                    Set<String> keys = redisTemplate.opsForSet().members(userIndexKey);
                    if (keys != null) {
                        for (String key : keys) {
                            if (!redisTemplate.hasKey(key)) {
                                // 数据已过期，从索引中移除
                                redisTemplate.opsForSet().remove(userIndexKey, key);
                                deletedCount++;
                            }
                        }
                    }
                }
            }
            
            logger.info("Cleaned up {} expired working memory entries from user indexes", deletedCount);
            return deletedCount;
        } catch (Exception e) {
            logger.error("Failed to delete expired working memory data", e);
            return 0;
        }
    }
    
    @Override
    public boolean exists(String key) {
        try {
            String fullKey = buildKey(key);
            return Boolean.TRUE.equals(redisTemplate.hasKey(fullKey));
        } catch (Exception e) {
            logger.error("Failed to check existence for key: {}", key, e);
            return false;
        }
    }
    
    @Override
    public StorageStats getStats() {
        try {
            String pattern = buildKey("*");
            Set<String> keys = redisTemplate.keys(pattern);
            
            long totalCount = keys != null ? keys.size() : 0;
            long totalSize = 0;
            
            if (keys != null && !keys.isEmpty()) {
                List<String> values = redisTemplate.opsForValue().multiGet(new ArrayList<>(keys));
                totalSize = values.stream()
                        .filter(Objects::nonNull)
                        .mapToLong(String::length)
                        .sum();
            }
            
            // 简单的响应时间和命中率统计
            double avgResponseTime = 1.0; // Redis通常响应很快
            double hitRate = 0.95; // 假设95%的命中率
            
            return new StorageStats(totalCount, totalSize, avgResponseTime, hitRate);
        } catch (Exception e) {
            logger.error("Failed to get storage stats", e);
            return new StorageStats(0, 0, 0, 0);
        }
    }
    
    // 私有辅助方法
    
    private String buildKey(String key) {
        return config.getKeyPrefix() + key;
    }
    
    private String buildUserIndexKey(String userId) {
        return config.getKeyPrefix() + "user_index:" + userId;
    }
    
    private void addToUserIndex(String userId, String key) {
        try {
            String userIndexKey = buildUserIndexKey(userId);
            redisTemplate.opsForSet().add(userIndexKey, key);
            // 设置用户索引的过期时间
            redisTemplate.expire(userIndexKey, config.getTtlSeconds() * 2, TimeUnit.SECONDS);
        } catch (Exception e) {
            logger.warn("Failed to add key to user index: userId={}, key={}", userId, key, e);
        }
    }
    
    private void removeFromUserIndex(String userId, String key) {
        try {
            String userIndexKey = buildUserIndexKey(userId);
            redisTemplate.opsForSet().remove(userIndexKey, key);
        } catch (Exception e) {
            logger.warn("Failed to remove key from user index: userId={}, key={}", userId, key, e);
        }
    }
    
    private WorkingMemoryData deserializeData(String jsonData) {
        try {
            return objectMapper.readValue(jsonData, WorkingMemoryData.class);
        } catch (JsonProcessingException e) {
            logger.warn("Failed to deserialize working memory data: {}", jsonData, e);
            return null;
        }
    }
    
    private boolean matchesConditions(WorkingMemoryData data, Map<String, Object> conditions) {
        for (Map.Entry<String, Object> entry : conditions.entrySet()) {
            String key = entry.getKey();
            Object value = entry.getValue();
            
            switch (key) {
                case "userId":
                    if (!Objects.equals(data.getUserId(), value)) return false;
                    break;
                case "conversationId":
                    if (!Objects.equals(data.getConversationId(), value)) return false;
                    break;
                case "contextType":
                    if (!Objects.equals(data.getContextType(), value)) return false;
                    break;
                case "minAccessCount":
                    if (data.getAccessCount() < (Integer) value) return false;
                    break;
                default:
                    // 忽略未知条件
                    break;
            }
        }
        return true;
    }
    
}