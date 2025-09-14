package cn.hehouhui.example.rag.context.persistence;

import cn.hehouhui.example.rag.context.persistence.impl.ChromaSemanticMemoryRepository;
import cn.hehouhui.example.rag.context.persistence.impl.MongoUserProfileRepository;
import cn.hehouhui.example.rag.context.persistence.impl.JpaEpisodicMemoryRepository;
import cn.hehouhui.example.rag.context.persistence.impl.RedisWorkingMemoryRepository;
import cn.hehouhui.example.rag.context.persistence.model.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * 上下文持久化管理器
 * 统一管理不同类型的上下文存储，提供统一接口和配置
 * 
 * @author HeHui
 * @date 2025-01-15
 */
@Component
public class ContextPersistenceManager {
    
    private static final Logger logger = LoggerFactory.getLogger(ContextPersistenceManager.class);
    
    @Autowired
    private RedisWorkingMemoryRepository workingMemoryRepository;
    
    @Autowired
    private ChromaSemanticMemoryRepository semanticMemoryRepository;
    
    @Autowired
    private JpaEpisodicMemoryRepository episodicMemoryRepository;
    
    @Autowired
    private MongoUserProfileRepository userProfileRepository;
    
    @Autowired
    private PersistenceConfiguration persistenceConfig;
    
    // 缓存统计信息
    private final Map<String, ContextPersistenceRepository.StorageStats> statsCache = new ConcurrentHashMap<>();
    private volatile LocalDateTime lastStatsUpdate = LocalDateTime.now();
    
    @PostConstruct
    public void initialize() {
        logger.info("Initializing Context Persistence Manager");
        
        // 验证配置
        validateConfiguration();
        
        // 预热连接
        warmupConnections();
        
        logger.info("Context Persistence Manager initialized successfully");
    }
    
    // ==================== 工作记忆操作 ====================
    
    /**
     * 保存工作记忆数据
     */
    public boolean saveWorkingMemory(String userId, String conversationId, WorkingMemoryData data) {
        try {
            String key = generateWorkingMemoryKey(userId, conversationId);
            Integer ttl = persistenceConfig.getWorkingMemory().getTtlSeconds();
            return workingMemoryRepository.save(key, data, ttl);
        } catch (Exception e) {
            logger.error("Failed to save working memory for user: {}, conversation: {}", userId, conversationId, e);
            return false;
        }
    }
    
    /**
     * 获取工作记忆数据
     */
    public Optional<WorkingMemoryData> getWorkingMemory(String userId, String conversationId) {
        try {
            String key = generateWorkingMemoryKey(userId, conversationId);
            return workingMemoryRepository.findByKey(key);
        } catch (Exception e) {
            logger.error("Failed to get working memory for user: {}, conversation: {}", userId, conversationId, e);
            return Optional.empty();
        }
    }
    
    /**
     * 获取用户的所有工作记忆
     */
    public List<WorkingMemoryData> getUserWorkingMemories(String userId, int limit) {
        try {
            return workingMemoryRepository.findByUserId(userId, limit);
        } catch (Exception e) {
            logger.error("Failed to get working memories for user: {}", userId, e);
            return Collections.emptyList();
        }
    }
    
    // ==================== 语义记忆操作 ====================
    
    /**
     * 保存语义记忆数据
     */
    public boolean saveSemanticMemory(String userId, String conversationId, SemanticMemoryData data) {
        try {
            String key = generateSemanticMemoryKey(userId, data.getId());
            return semanticMemoryRepository.save(key, data, null); // 语义记忆通常不设置TTL
        } catch (Exception e) {
            logger.error("Failed to save semantic memory for user: {}, id: {}", userId, data.getId(), e);
            return false;
        }
    }
    
    /**
     * 向量相似性搜索
     */
    public List<ChromaSemanticMemoryRepository.VectorSearchResult<SemanticMemoryData>> searchSimilarSemanticMemories(
            float[] queryVector, int topK, double threshold) {
        try {
            return semanticMemoryRepository.similaritySearch(queryVector, topK, threshold);
        } catch (Exception e) {
            logger.error("Failed to search similar semantic memories", e);
            return Collections.emptyList();
        }
    }
    
    /**
     * 获取用户的语义记忆
     */
    public List<SemanticMemoryData> getUserSemanticMemories(String userId, int limit) {
        try {
            return semanticMemoryRepository.findByUserId(userId, limit);
        } catch (Exception e) {
            logger.error("Failed to get semantic memories for user: {}", userId, e);
            return Collections.emptyList();
        }
    }
    
    // ==================== 情节记忆操作 ====================
    
    /**
     * 保存情节记忆数据
     */
    public boolean saveEpisodicMemory(String userId, String conversationId, EpisodicMemoryData data) {
        try {
            String key = generateEpisodicMemoryKey(userId, data.getId());
            return episodicMemoryRepository.save(key, data, null);
        } catch (Exception e) {
            logger.error("Failed to save episodic memory for user: {}, id: {}", userId, data.getId(), e);
            return false;
        }
    }
    
    /**
     * 获取用户的情节记忆（时间范围）
     */
    public List<EpisodicMemoryData> getUserEpisodicMemories(String userId, LocalDateTime startTime, 
                                                          LocalDateTime endTime, int limit) {
        try {
            return episodicMemoryRepository.findByTimeRange(userId, startTime, endTime, limit);
        } catch (Exception e) {
            logger.error("Failed to get episodic memories for user: {} in time range", userId, e);
            return Collections.emptyList();
        }
    }
    
    /**
     * 获取对话的情节记忆
     */
    public List<EpisodicMemoryData> getConversationEpisodicMemories(String conversationId, int limit) {
        try {
            return episodicMemoryRepository.findByConversationId(conversationId, limit);
        } catch (Exception e) {
            logger.error("Failed to get episodic memories for conversation: {}", conversationId, e);
            return Collections.emptyList();
        }
    }
    
    // ==================== 用户画像操作 ====================
    
    /**
     * 保存用户画像数据
     */
    public boolean saveUserProfile(String userId, UserProfileData data) {
        try {
            String key = generateUserProfileKey(userId);
            return userProfileRepository.save(key, data, null);
        } catch (Exception e) {
            logger.error("Failed to save user profile for user: {}", userId, e);
            return false;
        }
    }
    
    /**
     * 获取用户画像
     */
    public Optional<UserProfileData> getUserProfile(String userId) {
        try {
            String key = generateUserProfileKey(userId);
            return userProfileRepository.findByKey(key);
        } catch (Exception e) {
            logger.error("Failed to get user profile for user: {}", userId, e);
            return Optional.empty();
        }
    }
    
    /**
     * 查找相似用户
     */
    public List<UserProfileData> findSimilarUsers(String userId, int limit) {
        try {
            return userProfileRepository.findSimilarUsers(userId, limit);
        } catch (Exception e) {
            logger.error("Failed to find similar users for user: {}", userId, e);
            return Collections.emptyList();
        }
    }
    
    // ==================== 综合查询操作 ====================
    
    /**
     * 获取用户的完整上下文信息
     */
    public CompletableFuture<UserContextSnapshot> getUserCompleteContext(String userId, String conversationId) {
        return CompletableFuture.supplyAsync(() -> {
            UserContextSnapshot snapshot = new UserContextSnapshot();
            snapshot.setUserId(userId);
            snapshot.setConversationId(conversationId);
            snapshot.setSnapshotTime(LocalDateTime.now());
            
            try {
                // 并行获取各类数据
                CompletableFuture<Optional<WorkingMemoryData>> workingMemoryFuture = 
                        CompletableFuture.supplyAsync(() -> getWorkingMemory(userId, conversationId));
                
                CompletableFuture<List<SemanticMemoryData>> semanticMemoryFuture = 
                        CompletableFuture.supplyAsync(() -> getUserSemanticMemories(userId, 50));
                
                CompletableFuture<List<EpisodicMemoryData>> episodicMemoryFuture = 
                        CompletableFuture.supplyAsync(() -> 
                                getUserEpisodicMemories(userId, LocalDateTime.now().minusDays(30), LocalDateTime.now(), 100));
                
                CompletableFuture<Optional<UserProfileData>> userProfileFuture = 
                        CompletableFuture.supplyAsync(() -> getUserProfile(userId));
                
                // 等待所有任务完成
                CompletableFuture.allOf(workingMemoryFuture, semanticMemoryFuture, episodicMemoryFuture, userProfileFuture).join();
                
                // 设置结果
                snapshot.setWorkingMemory(workingMemoryFuture.get().orElse(null));
                snapshot.setSemanticMemories(semanticMemoryFuture.get());
                snapshot.setEpisodicMemories(episodicMemoryFuture.get());
                snapshot.setUserProfile(userProfileFuture.get().orElse(null));
                
            } catch (Exception e) {
                logger.error("Failed to get complete context for user: {}, conversation: {}", userId, conversationId, e);
            }
            
            return snapshot;
        });
    }
    
    /**
     * 批量保存上下文数据
     */
    public CompletableFuture<BatchSaveResult> batchSaveContext(String userId, String conversationId, 
                                                             WorkingMemoryData workingMemory,
                                                             List<SemanticMemoryData> semanticMemories,
                                                             List<EpisodicMemoryData> episodicMemories,
                                                             UserProfileData userProfile) {
        return CompletableFuture.supplyAsync(() -> {
            BatchSaveResult result = new BatchSaveResult();
            
            // 保存工作记忆
            if (workingMemory != null) {
                result.setWorkingMemorySaved(saveWorkingMemory(userId, conversationId, workingMemory));
            }
            
            // 保存语义记忆
            if (semanticMemories != null && !semanticMemories.isEmpty()) {
                int savedCount = 0;
                for (SemanticMemoryData data : semanticMemories) {
                    if (saveSemanticMemory(userId, conversationId, data)) {
                        savedCount++;
                    }
                }
                result.setSemanticMemoriesSaved(savedCount);
                result.setSemanticMemoriesTotal(semanticMemories.size());
            }
            
            // 保存情节记忆
            if (episodicMemories != null && !episodicMemories.isEmpty()) {
                int savedCount = 0;
                for (EpisodicMemoryData data : episodicMemories) {
                    if (saveEpisodicMemory(userId, conversationId, data)) {
                        savedCount++;
                    }
                }
                result.setEpisodicMemoriesSaved(savedCount);
                result.setEpisodicMemoriesTotal(episodicMemories.size());
            }
            
            // 保存用户画像
            if (userProfile != null) {
                result.setUserProfileSaved(saveUserProfile(userId, userProfile));
            }
            
            return result;
        });
    }
    
    // ==================== 维护操作 ====================
    
    /**
     * 清理过期数据（定时任务）
     */
    @Scheduled(fixedRate = 3600000) // 每小时执行一次
    public void cleanupExpiredData() {
        logger.info("Starting cleanup of expired context data");
        
        LocalDateTime cutoffTime = LocalDateTime.now().minusHours(24);
        
        try {
            // 清理各类过期数据
            long workingMemoryDeleted = workingMemoryRepository.deleteExpiredData(cutoffTime);
            long episodicMemoryDeleted = episodicMemoryRepository.deleteExpiredData(cutoffTime.minusDays(90)); // 情节记忆保留更久
            long userProfileDeleted = userProfileRepository.deleteExpiredData(cutoffTime.minusDays(365)); // 用户画像保留一年
            
            logger.info("Cleanup completed - Working Memory: {}, Episodic Memory: {}, User Profile: {} entries deleted",
                    workingMemoryDeleted, episodicMemoryDeleted, userProfileDeleted);
        } catch (Exception e) {
            logger.error("Failed to cleanup expired data", e);
        }
    }
    
    /**
     * 清理过期的工作记忆
     */
    public void cleanupExpiredWorkingMemory() {
        try {
            workingMemoryRepository.deleteExpiredData(LocalDateTime.now().minusDays(7));
            logger.debug("工作记忆过期数据清理完成");
        } catch (Exception e) {
            logger.error("清理工作记忆过期数据时发生异常", e);
        }
    }
    
    /**
     * 获取工作记忆统计信息
     */
    public Map<String, Object> getWorkingMemoryStatistics() {
        try {
            ContextPersistenceRepository.StorageStats stats = workingMemoryRepository.getStats();
            Map<String, Object> result = new HashMap<>();
            result.put("totalCount", stats.getTotalCount());
            result.put("totalSize", stats.getTotalSize());
            result.put("avgResponseTime", stats.getAvgResponseTime());
            result.put("hitRate", stats.getHitRate());
            result.put("repository", "Redis");
            return result;
        } catch (Exception e) {
            logger.error("获取工作记忆统计信息时发生异常", e);
            return Map.of("error", e.getMessage());
        }
    }
    
    /**
     * 获取存储统计信息
     */
    public Map<String, ContextPersistenceRepository.StorageStats> getStorageStats() {
        // 如果缓存未过期，直接返回
        if (LocalDateTime.now().minusMinutes(5).isBefore(lastStatsUpdate)) {
            return new HashMap<>(statsCache);
        }
        
        Map<String, ContextPersistenceRepository.StorageStats> stats = new HashMap<>();
        
        try {
            stats.put("working_memory", workingMemoryRepository.getStats());
            stats.put("semantic_memory", semanticMemoryRepository.getStats());
            stats.put("episodic_memory", episodicMemoryRepository.getStats());
            stats.put("user_profile", userProfileRepository.getStats());
            
            // 更新缓存
            statsCache.clear();
            statsCache.putAll(stats);
            lastStatsUpdate = LocalDateTime.now();
            
        } catch (Exception e) {
            logger.error("Failed to get storage stats", e);
        }
        
        return stats;
    }
    
    // ==================== 私有辅助方法 ====================
    
    private void validateConfiguration() {
        if (persistenceConfig == null) {
            throw new IllegalStateException("Persistence configuration is not available");
        }
        
        // 验证各个配置项
        if (persistenceConfig.getWorkingMemory() == null) {
            throw new IllegalStateException("Working memory configuration is missing");
        }
        if (persistenceConfig.getSemanticMemory() == null) {
            throw new IllegalStateException("Semantic memory configuration is missing");
        }
        if (persistenceConfig.getEpisodicMemory() == null) {
            throw new IllegalStateException("Episodic memory configuration is missing");
        }
        if (persistenceConfig.getUserProfile() == null) {
            throw new IllegalStateException("User profile configuration is missing");
        }
        
        logger.info("Persistence configuration validated successfully");
    }
    
    private void warmupConnections() {
        try {
            // 预热各个存储连接
            CompletableFuture.allOf(
                    CompletableFuture.runAsync(() -> workingMemoryRepository.getStats()),
                    CompletableFuture.runAsync(() -> semanticMemoryRepository.getStats()),
                    CompletableFuture.runAsync(() -> episodicMemoryRepository.getStats()),
                    CompletableFuture.runAsync(() -> userProfileRepository.getStats())
            ).join();
            
            logger.info("Storage connections warmed up successfully");
        } catch (Exception e) {
            logger.warn("Failed to warm up some storage connections", e);
        }
    }
    
    private String generateWorkingMemoryKey(String userId, String conversationId) {
        return String.format("wm:%s:%s", userId, conversationId);
    }
    
    private String generateSemanticMemoryKey(String userId, String dataId) {
        return String.format("sm:%s:%s", userId, dataId);
    }
    
    private String generateEpisodicMemoryKey(String userId, String dataId) {
        return String.format("em:%s:%s", userId, dataId);
    }
    
    private String generateUserProfileKey(String userId) {
        return String.format("up:%s", userId);
    }
    
    // ==================== 内部数据类 ====================
    
    /**
     * 用户上下文快照
     */
    public static class UserContextSnapshot {
        private String userId;
        private String conversationId;
        private LocalDateTime snapshotTime;
        private WorkingMemoryData workingMemory;
        private List<SemanticMemoryData> semanticMemories;
        private List<EpisodicMemoryData> episodicMemories;
        private UserProfileData userProfile;
        
        // Getters and Setters
        public String getUserId() { return userId; }
        public void setUserId(String userId) { this.userId = userId; }
        
        public String getConversationId() { return conversationId; }
        public void setConversationId(String conversationId) { this.conversationId = conversationId; }
        
        public LocalDateTime getSnapshotTime() { return snapshotTime; }
        public void setSnapshotTime(LocalDateTime snapshotTime) { this.snapshotTime = snapshotTime; }
        
        public WorkingMemoryData getWorkingMemory() { return workingMemory; }
        public void setWorkingMemory(WorkingMemoryData workingMemory) { this.workingMemory = workingMemory; }
        
        public List<SemanticMemoryData> getSemanticMemories() { return semanticMemories; }
        public void setSemanticMemories(List<SemanticMemoryData> semanticMemories) { this.semanticMemories = semanticMemories; }
        
        public List<EpisodicMemoryData> getEpisodicMemories() { return episodicMemories; }
        public void setEpisodicMemories(List<EpisodicMemoryData> episodicMemories) { this.episodicMemories = episodicMemories; }
        
        public UserProfileData getUserProfile() { return userProfile; }
        public void setUserProfile(UserProfileData userProfile) { this.userProfile = userProfile; }
    }
    
    /**
     * 批量保存结果
     */
    public static class BatchSaveResult {
        private boolean workingMemorySaved;
        private int semanticMemoriesSaved;
        private int semanticMemoriesTotal;
        private int episodicMemoriesSaved;
        private int episodicMemoriesTotal;
        private boolean userProfileSaved;
        
        // Getters and Setters
        public boolean isWorkingMemorySaved() { return workingMemorySaved; }
        public void setWorkingMemorySaved(boolean workingMemorySaved) { this.workingMemorySaved = workingMemorySaved; }
        
        public int getSemanticMemoriesSaved() { return semanticMemoriesSaved; }
        public void setSemanticMemoriesSaved(int semanticMemoriesSaved) { this.semanticMemoriesSaved = semanticMemoriesSaved; }
        
        public int getSemanticMemoriesTotal() { return semanticMemoriesTotal; }
        public void setSemanticMemoriesTotal(int semanticMemoriesTotal) { this.semanticMemoriesTotal = semanticMemoriesTotal; }
        
        public int getEpisodicMemoriesSaved() { return episodicMemoriesSaved; }
        public void setEpisodicMemoriesSaved(int episodicMemoriesSaved) { this.episodicMemoriesSaved = episodicMemoriesSaved; }
        
        public int getEpisodicMemoriesTotal() { return episodicMemoriesTotal; }
        public void setEpisodicMemoriesTotal(int episodicMemoriesTotal) { this.episodicMemoriesTotal = episodicMemoriesTotal; }
        
        public boolean isUserProfileSaved() { return userProfileSaved; }
        public void setUserProfileSaved(boolean userProfileSaved) { this.userProfileSaved = userProfileSaved; }
        
        public boolean isAllSuccessful() {
            return workingMemorySaved && 
                   semanticMemoriesSaved == semanticMemoriesTotal &&
                   episodicMemoriesSaved == episodicMemoriesTotal &&
                   userProfileSaved;
        }
    }
}