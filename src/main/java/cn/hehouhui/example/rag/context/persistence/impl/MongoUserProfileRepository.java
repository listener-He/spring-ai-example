package cn.hehouhui.example.rag.context.persistence.impl;

import cn.hehouhui.example.rag.context.persistence.ContextPersistenceRepository;
import cn.hehouhui.example.rag.context.persistence.PersistenceConfiguration;
import cn.hehouhui.example.rag.context.persistence.model.UserProfileData;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Repository;
import jakarta.annotation.PostConstruct;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * MongoDB实现的用户画像持久化存储
 * 使用Spring Data MongoDB Template
 * 特点：文档存储、复杂查询、灵活结构
 * 
 * @author HeHui
 * @date 2025-01-15
 */
@Repository
public class MongoUserProfileRepository implements ContextPersistenceRepository<UserProfileData> {
    
    private static final Logger logger = LoggerFactory.getLogger(MongoUserProfileRepository.class);
    private static final String COLLECTION_NAME = "user_profiles";
    
    @Autowired
    private MongoTemplate mongoTemplate;
    
    @Autowired
    private PersistenceConfiguration persistenceConfig;
    
    @PostConstruct
    public void initialize() {
        try {
            // 确保集合存在
            if (!mongoTemplate.collectionExists(COLLECTION_NAME)) {
                mongoTemplate.createCollection(COLLECTION_NAME);
            }
            
            // 创建索引
            createIndexes();
            
            logger.info("MongoDB用户画像存储库初始化成功");
        } catch (Exception e) {
            logger.error("MongoDB用户画像存储库初始化失败", e);
            throw new RuntimeException("Failed to initialize MongoDB user profile repository", e);
        }
    }
    
    @Override
    public boolean save(String key, UserProfileData data, Integer ttl) {
        try {
            data.setId(key);
            data.setCreatedTime(LocalDateTime.now());
            data.setLastAccessTime(LocalDateTime.now());
            
            mongoTemplate.save(data, COLLECTION_NAME);
            
            logger.debug("保存用户画像成功: key={}, userId={}", key, data.getUserId());
            return true;
        } catch (Exception e) {
            logger.error("保存用户画像失败: key={}", key, e);
            return false;
        }
    }
    
    @Override
    public Optional<UserProfileData> findByKey(String key) {
        try {
            Query query = new Query(Criteria.where("id").is(key));
            UserProfileData result = mongoTemplate.findOne(query, UserProfileData.class, COLLECTION_NAME);
            
            if (result != null) {
                // 更新访问统计
                updateAccessStatistics(key);
                return Optional.of(result);
            }
            
            return Optional.empty();
        } catch (Exception e) {
            logger.error("查询用户画像失败: key={}", key, e);
            return Optional.empty();
        }
    }
    
    @Override
    public List<UserProfileData> findByUserId(String userId, int limit) {
        try {
            Query query = new Query(Criteria.where("userId").is(userId))
                .with(Sort.by(Sort.Direction.DESC, "updatedTime"))
                .limit(limit);
            
            return mongoTemplate.find(query, UserProfileData.class, COLLECTION_NAME);
        } catch (Exception e) {
            logger.error("按用户ID查询画像失败: userId={}", userId, e);
            return Collections.emptyList();
        }
    }
    
    @Override
    public List<UserProfileData> findByConversationId(String conversationId, int limit) {
        try {
            Query query = new Query(Criteria.where("contextualInfo.conversationId").is(conversationId))
                .with(Sort.by(Sort.Direction.DESC, "updatedTime"))
                .limit(limit);
            
            return mongoTemplate.find(query, UserProfileData.class, COLLECTION_NAME);
        } catch (Exception e) {
            logger.error("按会话ID查询画像失败: conversationId={}", conversationId, e);
            return Collections.emptyList();
        }
    }
    
    @Override
    public List<UserProfileData> findByTimeRange(String userId, LocalDateTime startTime, LocalDateTime endTime, int limit) {
        try {
            Criteria criteria = Criteria.where("userId").is(userId);
            
            if (startTime != null && endTime != null) {
                criteria = criteria.and("createdTime").gte(startTime).lte(endTime);
            } else if (startTime != null) {
                criteria = criteria.and("createdTime").gte(startTime);
            } else if (endTime != null) {
                criteria = criteria.and("createdTime").lte(endTime);
            }
            
            Query query = new Query(criteria)
                .with(Sort.by(Sort.Direction.DESC, "createdTime"))
                .limit(limit);
            
            return mongoTemplate.find(query, UserProfileData.class, COLLECTION_NAME);
        } catch (Exception e) {
            logger.error("按时间范围查询画像失败: userId={}", userId, e);
            return Collections.emptyList();
        }
    }
    
    @Override
    public List<UserProfileData> findByConditions(Map<String, Object> conditions, int limit) {
        try {
            Criteria criteria = new Criteria();
            List<Criteria> criteriaList = new ArrayList<>();
            
            for (Map.Entry<String, Object> entry : conditions.entrySet()) {
                String key = entry.getKey();
                Object value = entry.getValue();
                
                switch (key) {
                    case "domain":
                        criteriaList.add(Criteria.where("domain").is(value));
                        break;
                    case "minConfidenceScore":
                        criteriaList.add(Criteria.where("confidenceScore").gte(value));
                        break;
                    case "maxConfidenceScore":
                        criteriaList.add(Criteria.where("confidenceScore").lte(value));
                        break;
                    case "expertise":
                        if (value instanceof List) {
                            criteriaList.add(Criteria.where("expertise").in((List<?>) value));
                        }
                        break;
                    case "minQueries":
                        criteriaList.add(Criteria.where("interactionHistory.totalQueries").gte(value));
                        break;
                }
            }
            
            if (!criteriaList.isEmpty()) {
                criteria = criteria.andOperator(criteriaList.toArray(new Criteria[0]));
            }
            
            Query query = new Query(criteria)
                .with(Sort.by(Sort.Direction.DESC, "confidenceScore"))
                .limit(limit);
            
            return mongoTemplate.find(query, UserProfileData.class, COLLECTION_NAME);
        } catch (Exception e) {
            logger.error("按条件查询画像失败: conditions={}", conditions, e);
            return Collections.emptyList();
        }
    }
    
    @Override
    public boolean update(String key, UserProfileData data) {
        try {
            Query query = new Query(Criteria.where("id").is(key));
            Update update = new Update()
                .set("domain", data.getDomain())
                .set("industry", data.getIndustry())
                .set("useCase", data.getUseCase())
                .set("experienceLevel", data.getExperienceLevel())
                .set("preferences", data.getPreferences())
                .set("frequentEntities", data.getFrequentEntities())
                .set("tags", data.getTags())
                .set("confidenceScore", data.getConfidenceScore())
                .set("lastAccessTime", LocalDateTime.now());
            
            mongoTemplate.updateFirst(query, update, UserProfileData.class, COLLECTION_NAME);
            
            logger.debug("更新用户画像成功: key={}", key);
            return true;
        } catch (Exception e) {
            logger.error("更新用户画像失败: key={}", key, e);
            return false;
        }
    }
    
    @Override
    public boolean delete(String key) {
        try {
            Query query = new Query(Criteria.where("id").is(key));
            mongoTemplate.remove(query, UserProfileData.class, COLLECTION_NAME);
            
            logger.debug("删除用户画像成功: key={}", key);
            return true;
        } catch (Exception e) {
            logger.error("删除用户画像失败: key={}", key, e);
            return false;
        }
    }
    
    @Override
    public long deleteExpiredData(LocalDateTime beforeTime) {
        try {
            Query query = new Query(Criteria.where("lastAccessTime").lt(beforeTime)
                .orOperator(
                    Criteria.where("confidenceScore").lt(0.3),
                    Criteria.where("interactionHistory.totalQueries").lt(5)
                ));
            
            long count = mongoTemplate.count(query, UserProfileData.class, COLLECTION_NAME);
            mongoTemplate.remove(query, UserProfileData.class, COLLECTION_NAME);
            
            logger.info("清理过期用户画像完成，删除数量: {}", count);
            return count;
        } catch (Exception e) {
            logger.error("清理过期用户画像失败", e);
            return 0;
        }
    }
    
    @Override
    public boolean exists(String key) {
        try {
            Query query = new Query(Criteria.where("id").is(key));
            return mongoTemplate.exists(query, UserProfileData.class, COLLECTION_NAME);
        } catch (Exception e) {
            logger.error("检查用户画像存在性失败: key={}", key, e);
            return false;
        }
    }
    
    @Override
    public ContextPersistenceRepository.StorageStats getStats() {
        try {
            long totalCount = mongoTemplate.count(new Query(), UserProfileData.class, COLLECTION_NAME);
            
            // 活跃用户统计（最近30天）
            LocalDateTime thirtyDaysAgo = LocalDateTime.now().minusDays(30);
            Query activeQuery = new Query(Criteria.where("lastAccessTime").gte(thirtyDaysAgo));
            long activeCount = mongoTemplate.count(activeQuery, UserProfileData.class, COLLECTION_NAME);
            
            // 高置信度用户统计
            Query highConfidenceQuery = new Query(Criteria.where("confidenceScore").gte(0.8));
            long highConfidenceCount = mongoTemplate.count(highConfidenceQuery, UserProfileData.class, COLLECTION_NAME);
            
            Map<String, Object> details = new HashMap<>();
            details.put("total", totalCount);
            details.put("active", activeCount);
            details.put("highConfidence", highConfidenceCount);
            
            return new ContextPersistenceRepository.StorageStats(totalCount, 0L, 1.0, 0.9);
        } catch (Exception e) {
            logger.error("获取存储统计失败", e);
            return new ContextPersistenceRepository.StorageStats(0L, 0L, 0.0, 0.0);
        }
    }
    
    /**
     * 查找相似用户
     */
    public List<UserProfileData> findSimilarUsers(String userId, int limit) {
        try {
            // 首先获取目标用户的画像
            Optional<UserProfileData> targetUser = findByUserId(userId, 1).stream().findFirst();
            if (targetUser.isEmpty()) {
                return Collections.emptyList();
            }
            
            UserProfileData target = targetUser.get();
            
            // 构建相似性查询条件
            Criteria criteria = new Criteria().andOperator(
                Criteria.where("userId").ne(userId), // 排除自己
                new Criteria().orOperator(
                    Criteria.where("domain").is(target.getDomain()),
                    Criteria.where("experienceLevel").is(target.getExperienceLevel()),
                    Criteria.where("confidenceScore")
                        .gte(target.getConfidenceScore() - 0.2)
                        .lte(target.getConfidenceScore() + 0.2)
                )
            );
            
            Query query = new Query(criteria)
                .with(Sort.by(Sort.Direction.DESC, "confidenceScore"))
                .limit(limit);
            
            return mongoTemplate.find(query, UserProfileData.class, COLLECTION_NAME);
        } catch (Exception e) {
            logger.error("查询相似用户失败: userId={}", userId, e);
            return Collections.emptyList();
        }
    }
    
    /**
     * 获取用户画像分布统计
     */
    public Map<String, Long> getProfileDistribution(String field) {
        try {
            // 使用聚合查询统计分布
            // 这里简化实现，实际可以使用MongoDB的聚合管道
            Map<String, Long> distribution = new HashMap<>();
            
            Query query = new Query();
            List<UserProfileData> profiles = mongoTemplate.find(query, UserProfileData.class, COLLECTION_NAME);
            
            for (UserProfileData profile : profiles) {
                String value = getFieldValue(profile, field);
                if (value != null) {
                    distribution.merge(value, 1L, Long::sum);
                }
            }
            
            return distribution;
        } catch (Exception e) {
            logger.error("获取画像分布统计失败: field={}", field, e);
            return Collections.emptyMap();
        }
    }
    
    /**
     * 创建索引
     */
    private void createIndexes() {
        try {
            // 用户ID索引
            mongoTemplate.indexOps(COLLECTION_NAME)
                .ensureIndex(new Index().on("userId", Sort.Direction.ASC));
            
            // 领域索引
            mongoTemplate.indexOps(COLLECTION_NAME)
                .ensureIndex(new Index().on("domain", Sort.Direction.ASC));
            
            // 置信度索引
            mongoTemplate.indexOps(COLLECTION_NAME)
                .ensureIndex(new Index().on("confidenceScore", Sort.Direction.DESC));
            
            // 时间索引
            mongoTemplate.indexOps(COLLECTION_NAME)
                .ensureIndex(new Index().on("lastAccessTime", Sort.Direction.DESC));
            
            // 复合索引
            mongoTemplate.indexOps(COLLECTION_NAME)
                .ensureIndex(new Index()
                    .on("userId", Sort.Direction.ASC)
                    .on("domain", Sort.Direction.ASC));
            
            logger.debug("MongoDB索引创建完成");
        } catch (Exception e) {
            logger.warn("创建MongoDB索引失败", e);
        }
    }
    
    /**
     * 更新访问统计信息
     */
    private void updateAccessStatistics(String key) {
        try {
            Query query = new Query(Criteria.where("id").is(key));
            Update update = new Update()
                .inc("accessCount", 1)
                .set("lastAccessTime", LocalDateTime.now());
            
            mongoTemplate.updateFirst(query, update, UserProfileData.class, COLLECTION_NAME);
        } catch (Exception e) {
            logger.warn("更新访问统计失败: key={}", key, e);
        }
    }
    
    /**
     * 获取字段值
     */
    private String getFieldValue(UserProfileData profile, String field) {
        switch (field) {
            case "domain":
                return profile.getDomain();
            case "confidenceLevel":
                double score = profile.getConfidenceScore();
                if (score >= 0.8) return "high";
                if (score >= 0.5) return "medium";
                return "low";
            default:
                return null;
        }
    }
    
}