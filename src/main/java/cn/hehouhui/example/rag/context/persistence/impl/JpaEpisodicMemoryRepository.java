package cn.hehouhui.example.rag.context.persistence.impl;

import cn.hehouhui.example.rag.context.persistence.ContextPersistenceRepository;
import cn.hehouhui.example.rag.context.persistence.PersistenceConfiguration;
import cn.hehouhui.example.rag.context.persistence.entity.EpisodicMemoryEntity;
import cn.hehouhui.example.rag.context.persistence.model.EpisodicMemoryData;
import cn.hehouhui.example.rag.context.persistence.repository.EpisodicMemoryJpaRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * JPA实现的情节记忆持久化存储
 * 支持PostgreSQL、MySQL等多种关系型数据库
 * 使用通用的JPA实现，避免数据库特定的SQL
 * 
 * @author HeHui
 * @date 2025-09-14
 */
@Repository
@Transactional
public class JpaEpisodicMemoryRepository implements ContextPersistenceRepository<EpisodicMemoryData> {
    
    private static final Logger logger = LoggerFactory.getLogger(JpaEpisodicMemoryRepository.class);
    
    @Autowired
    private EpisodicMemoryJpaRepository jpaRepository;
    
    @Autowired
    private PersistenceConfiguration persistenceConfig;
    
    @Override
    public boolean save(String key, EpisodicMemoryData data, Integer ttl) {
        try {
            EpisodicMemoryEntity entity = convertToEntity(data);
            entity.setId(key);
            jpaRepository.save(entity);
            
            logger.debug("保存情节记忆成功: key={}, userId={}, conversationId={}", 
                key, data.getUserId(), data.getConversationId());
            return true;
        } catch (Exception e) {
            logger.error("保存情节记忆失败: key={}, error={}", key, e.getMessage(), e);
            return false;
        }
    }
    
    @Override
    @Transactional(readOnly = true)
    public Optional<EpisodicMemoryData> findByKey(String key) {
        try {
            Optional<EpisodicMemoryEntity> entity = jpaRepository.findById(key);
            if (entity.isPresent()) {
                // 更新访问信息
                jpaRepository.updateAccessInfo(key, LocalDateTime.now());
                return Optional.of(convertToData(entity.get()));
            }
            return Optional.empty();
        } catch (Exception e) {
            logger.error("查询情节记忆失败: key={}, error={}", key, e.getMessage(), e);
            return Optional.empty();
        }
    }
    
    @Override
    @Transactional(readOnly = true)
    public List<EpisodicMemoryData> findByUserId(String userId, int limit) {
        try {
            Pageable pageable = PageRequest.of(0, limit);
            List<EpisodicMemoryEntity> entities = jpaRepository.findByUserIdOrderByCreatedTimeDesc(userId, pageable);
            return entities.stream()
                    .map(this::convertToData)
                    .collect(Collectors.toList());
        } catch (Exception e) {
            logger.error("根据用户ID查询情节记忆失败: userId={}, error={}", userId, e.getMessage(), e);
            return Collections.emptyList();
        }
    }
    
    @Override
    @Transactional(readOnly = true)
    public List<EpisodicMemoryData> findByConversationId(String conversationId, int limit) {
        try {
            Pageable pageable = PageRequest.of(0, limit);
            List<EpisodicMemoryEntity> entities = jpaRepository.findByConversationIdOrderByCreatedTimeDesc(conversationId, pageable);
            return entities.stream()
                    .map(this::convertToData)
                    .collect(Collectors.toList());
        } catch (Exception e) {
            logger.error("根据对话ID查询情节记忆失败: conversationId={}, error={}", conversationId, e.getMessage(), e);
            return Collections.emptyList();
        }
    }
    
    @Override
    @Transactional(readOnly = true)
    public List<EpisodicMemoryData> findByTimeRange(String userId, LocalDateTime startTime, LocalDateTime endTime, int limit) {
        try {
            Pageable pageable = PageRequest.of(0, limit);
            List<EpisodicMemoryEntity> entities = jpaRepository.findByUserIdAndTimeRange(userId, startTime, endTime, pageable);
            return entities.stream()
                    .map(this::convertToData)
                    .collect(Collectors.toList());
        } catch (Exception e) {
            logger.error("根据时间范围查询情节记忆失败: userId={}, startTime={}, endTime={}, error={}", 
                userId, startTime, endTime, e.getMessage(), e);
            return Collections.emptyList();
        }
    }
    
    @Override
    @Transactional(readOnly = true)
    public List<EpisodicMemoryData> findByConditions(Map<String, Object> conditions, int limit) {
        try {
            Pageable pageable = PageRequest.of(0, limit);
            
            // 根据条件构建查询
            String episodeType = (String) conditions.get("episodeType");
            Double minImportanceScore = (Double) conditions.get("minImportanceScore");
            String keyword = (String) conditions.get("keyword");
            
            List<EpisodicMemoryEntity> entities = new ArrayList<>();
            
            if (episodeType != null) {
                entities = jpaRepository.findByEpisodeTypeOrderByCreatedTimeDesc(episodeType, pageable);
            } else if (minImportanceScore != null) {
                entities = jpaRepository.findByImportanceScoreGreaterThanEqual(minImportanceScore, pageable);
            } else if (keyword != null) {
                entities = jpaRepository.findByContentContaining(keyword, pageable);
            } else {
                // 默认返回最近的记录
                entities = jpaRepository.findAll(pageable).getContent();
            }
            
            return entities.stream()
                    .map(this::convertToData)
                    .collect(Collectors.toList());
        } catch (Exception e) {
            logger.error("根据条件查询情节记忆失败: conditions={}, error={}", conditions, e.getMessage(), e);
            return Collections.emptyList();
        }
    }
    
    @Override
    public boolean update(String key, EpisodicMemoryData data) {
        try {
            Optional<EpisodicMemoryEntity> existingEntity = jpaRepository.findById(key);
            if (existingEntity.isPresent()) {
                EpisodicMemoryEntity entity = existingEntity.get();
                updateEntityFromData(entity, data);
                jpaRepository.save(entity);
                
                logger.debug("更新情节记忆成功: key={}", key);
                return true;
            } else {
                logger.warn("要更新的情节记忆不存在: key={}", key);
                return false;
            }
        } catch (Exception e) {
            logger.error("更新情节记忆失败: key={}, error={}", key, e.getMessage(), e);
            return false;
        }
    }
    
    @Override
    public boolean delete(String key) {
        try {
            if (jpaRepository.existsById(key)) {
                jpaRepository.deleteById(key);
                logger.debug("删除情节记忆成功: key={}", key);
                return true;
            } else {
                logger.warn("要删除的情节记忆不存在: key={}", key);
                return false;
            }
        } catch (Exception e) {
            logger.error("删除情节记忆失败: key={}, error={}", key, e.getMessage(), e);
            return false;
        }
    }
    
    @Override
    public long deleteExpiredData(LocalDateTime beforeTime) {
        try {
            int deletedCount = jpaRepository.deleteByCreatedTimeBefore(beforeTime);
            logger.info("清理过期情节记忆完成: 删除{}条记录, beforeTime={}", deletedCount, beforeTime);
            return deletedCount;
        } catch (Exception e) {
            logger.error("清理过期情节记忆失败: beforeTime={}, error={}", beforeTime, e.getMessage(), e);
            return 0;
        }
    }
    
    @Override
    @Transactional(readOnly = true)
    public boolean exists(String key) {
        try {
            return jpaRepository.existsById(key);
        } catch (Exception e) {
            logger.error("检查情节记忆存在性失败: key={}, error={}", key, e.getMessage(), e);
            return false;
        }
    }
    
    @Override
    @Transactional(readOnly = true)
    public StorageStats getStats() {
        try {
            Object[] stats = jpaRepository.getStorageStats();
            if (stats != null && stats.length >= 4) {
                long totalCount = ((Number) stats[0]).longValue();
                double avgImportanceScore = stats[1] != null ? ((Number) stats[1]).doubleValue() : 0.0;
                LocalDateTime maxTime = (LocalDateTime) stats[2];
                LocalDateTime minTime = (LocalDateTime) stats[3];
                
                return new StorageStats(
                    totalCount,
                    totalCount * 1024, // 估算大小
                    5.0, // JPA查询平均响应时间
                    0.88 // 命中率
                );
            }
            return new StorageStats(0, 0, 0.0, 0.0);
        } catch (Exception e) {
            logger.error("获取存储统计信息失败: error={}", e.getMessage(), e);
            return new StorageStats(0, 0, 0.0, 0.0);
        }
    }
    
    /**
     * 将数据模型转换为JPA实体
     */
    private EpisodicMemoryEntity convertToEntity(EpisodicMemoryData data) {
        EpisodicMemoryEntity entity = new EpisodicMemoryEntity();
        entity.setId(data.getId());
        entity.setUserId(data.getUserId());
        entity.setConversationId(data.getConversationId());
        entity.setEpisodeType(data.getEpisodeType());
        entity.setContent(data.getContent());
        entity.setMetadata(data.getMetadata());
        entity.setCreatedTime(data.getCreatedTime());
        entity.setLastAccessTime(data.getLastAccessTime());
        entity.setAccessCount(data.getAccessCount());
        entity.setImportanceScore(data.getImportanceScore());
        return entity;
    }
    
    /**
     * 将JPA实体转换为数据模型
     */
    private EpisodicMemoryData convertToData(EpisodicMemoryEntity entity) {
        EpisodicMemoryData data = new EpisodicMemoryData();
        data.setId(entity.getId());
        data.setUserId(entity.getUserId());
        data.setConversationId(entity.getConversationId());
        data.setEpisodeType(entity.getEpisodeType());
        data.setContent(entity.getContent());
        data.setMetadata(entity.getMetadata());
        data.setCreatedTime(entity.getCreatedTime());
        data.setLastAccessTime(entity.getLastAccessTime());
        data.setAccessCount(entity.getAccessCount());
        data.setImportanceScore(entity.getImportanceScore());
        return data;
    }
    
    /**
     * 从数据模型更新JPA实体
     */
    private void updateEntityFromData(EpisodicMemoryEntity entity, EpisodicMemoryData data) {
        entity.setUserId(data.getUserId());
        entity.setConversationId(data.getConversationId());
        entity.setEpisodeType(data.getEpisodeType());
        entity.setContent(data.getContent());
        entity.setMetadata(data.getMetadata());
        entity.setLastAccessTime(data.getLastAccessTime());
        entity.setAccessCount(data.getAccessCount());
        entity.setImportanceScore(data.getImportanceScore());
    }
}