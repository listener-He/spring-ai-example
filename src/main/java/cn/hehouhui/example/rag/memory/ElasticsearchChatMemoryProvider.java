package cn.hehouhui.example.rag.memory;

import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDateTime;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Elasticsearch聊天记忆提供器
 * 负责管理和提供聊天记忆实例，支持会话级别的记忆管理
 * 
 * @author HeHui
 * @date 2025-08-15
 */
@Component
public class ElasticsearchChatMemoryProvider {

    private static final Logger log = LoggerFactory.getLogger(ElasticsearchChatMemoryProvider.class);

    private final ElasticsearchChatMemory elasticsearchChatMemory;

    public ElasticsearchChatMemoryProvider(ElasticsearchChatMemory elasticsearchChatMemory) {
        this.elasticsearchChatMemory = elasticsearchChatMemory;
    }
    
    // 会话记忆缓存，避免重复创建
    private final Map<String, ChatMemoryWrapper> memoryCache = new ConcurrentHashMap<>();
    
    // 定时清理任务执行器
    private final ScheduledExecutorService cleanupExecutor = Executors.newSingleThreadScheduledExecutor(
            r -> {
                Thread t = new Thread(r, "chat-memory-cleanup");
                t.setDaemon(true);
                return t;
            }
    );

    @Value("${rag.memory.cache.max-size:1000}")
    private int maxCacheSize;

    @Value("${rag.memory.cache.expire-minutes:30}")
    private int cacheExpireMinutes;

    @Value("${rag.memory.cleanup.interval-minutes:10}")
    private int cleanupIntervalMinutes;

    @Value("${rag.memory.auto-cleanup.enabled:true}")
    private boolean autoCleanupEnabled;

    /**
     * 初始化方法，启动定时清理任务
     */
    public void init() {
        if (autoCleanupEnabled) {
            // 启动缓存清理任务
            cleanupExecutor.scheduleAtFixedRate(
                    this::cleanupExpiredCache,
                    cleanupIntervalMinutes,
                    cleanupIntervalMinutes,
                    TimeUnit.MINUTES
            );
            
            // 启动过期记忆清理任务
            cleanupExecutor.scheduleAtFixedRate(
                    elasticsearchChatMemory::cleanupExpiredMemories,
                    60, // 1小时后开始
                    24 * 60, // 每24小时执行一次
                    TimeUnit.MINUTES
            );
            
            log.info("聊天记忆自动清理任务已启动，缓存清理间隔: {}分钟，过期记忆清理间隔: 24小时", 
                    cleanupIntervalMinutes);
        }
    }

    /**
     * 获取指定会话的聊天记忆
     */
    public ChatMemory getChatMemory(String conversationId) {
        if (conversationId == null || conversationId.trim().isEmpty()) {
            throw new IllegalArgumentException("会话ID不能为空");
        }

        return memoryCache.computeIfAbsent(conversationId, this::createChatMemoryWrapper)
                .getChatMemory();
    }

    /**
     * 获取会话记忆统计信息
     */
    public ElasticsearchChatMemory.ChatMemoryStats getMemoryStats(String conversationId) {
        if (conversationId == null || conversationId.trim().isEmpty()) {
            throw new IllegalArgumentException("会话ID不能为空");
        }

        return elasticsearchChatMemory.getMemoryStats(conversationId);
    }

    /**
     * 清除指定会话的记忆
     */
    public void clearMemory(String conversationId) {
        if (conversationId == null || conversationId.trim().isEmpty()) {
            log.warn("尝试清除空会话ID的记忆");
            return;
        }

        log.info("清除会话记忆: {}", conversationId);
        
        // 从缓存中移除
        memoryCache.remove(conversationId);
        
        // 从Elasticsearch中清除
        elasticsearchChatMemory.clear(conversationId);
        
        log.info("成功清除会话记忆: {}", conversationId);
    }

    /**
     * 批量清除多个会话的记忆
     */
    public void clearMemories(Set<String> conversationIds) {
        if (conversationIds == null || conversationIds.isEmpty()) {
            log.warn("尝试批量清除空的会话ID列表");
            return;
        }

        log.info("批量清除 {} 个会话的记忆", conversationIds.size());
        
        conversationIds.forEach(this::clearMemory);
        
        log.info("批量清除会话记忆完成");
    }

    /**
     * 获取所有活跃会话ID
     */
    public Set<String> getActiveConversationIds() {
        return memoryCache.keySet().stream()
                .filter(conversationId -> {
                    ChatMemoryWrapper wrapper = memoryCache.get(conversationId);
                    return wrapper != null && !wrapper.isExpired(cacheExpireMinutes);
                })
                .collect(Collectors.toSet());
    }

    /**
     * 获取缓存统计信息
     */
    public CacheStats getCacheStats() {
        int totalCached = memoryCache.size();
        int activeCached = (int) memoryCache.values().stream()
                .filter(wrapper -> !wrapper.isExpired(cacheExpireMinutes))
                .count();
        int expiredCached = totalCached - activeCached;

        return CacheStats.builder()
                .totalCached(totalCached)
                .activeCached(activeCached)
                .expiredCached(expiredCached)
                .maxCacheSize(maxCacheSize)
                .cacheExpireMinutes(cacheExpireMinutes)
                .build();
    }

    /**
     * 手动触发缓存清理
     */
    public void cleanupCache() {
        cleanupExpiredCache();
    }

    /**
     * 预热指定会话的记忆缓存
     */
    public void warmupMemory(String conversationId) {
        if (conversationId == null || conversationId.trim().isEmpty()) {
            log.warn("尝试预热空会话ID的记忆缓存");
            return;
        }

        log.debug("预热会话记忆缓存: {}", conversationId);
        
        // 触发缓存加载
        getChatMemory(conversationId);
        
        log.debug("会话记忆缓存预热完成: {}", conversationId);
    }

    /**
     * 批量预热多个会话的记忆缓存
     */
    public void warmupMemories(Set<String> conversationIds) {
        if (conversationIds == null || conversationIds.isEmpty()) {
            log.warn("尝试批量预热空的会话ID列表");
            return;
        }

        log.info("批量预热 {} 个会话的记忆缓存", conversationIds.size());
        
        conversationIds.parallelStream().forEach(this::warmupMemory);
        
        log.info("批量预热会话记忆缓存完成");
    }

    /**
     * 检查会话是否存在记忆
     */
    public boolean hasMemory(String conversationId) {
        if (conversationId == null || conversationId.trim().isEmpty()) {
            return false;
        }

        // 先检查缓存
        if (memoryCache.containsKey(conversationId)) {
            return true;
        }

        // 检查Elasticsearch中是否有记录
        ElasticsearchChatMemory.ChatMemoryStats stats = elasticsearchChatMemory.getMemoryStats(conversationId);
        return stats.getTotalMessages() > 0;
    }

    /**
     * 获取记忆提供器状态
     */
    public ProviderStatus getProviderStatus() {
        CacheStats cacheStats = getCacheStats();
        
        return ProviderStatus.builder()
                .healthy(true)
                .cacheStats(cacheStats)
                .autoCleanupEnabled(autoCleanupEnabled)
                .cleanupIntervalMinutes(cleanupIntervalMinutes)
                .lastCleanupTime(LocalDateTime.now()) // 简化实现，实际应该记录真实的清理时间
                .build();
    }

    /**
     * 销毁方法，清理资源
     */
    public void destroy() {
        log.info("正在关闭聊天记忆提供器...");
        
        cleanupExecutor.shutdown();
        try {
            if (!cleanupExecutor.awaitTermination(30, TimeUnit.SECONDS)) {
                cleanupExecutor.shutdownNow();
            }
        } catch (InterruptedException e) {
            cleanupExecutor.shutdownNow();
            Thread.currentThread().interrupt();
        }
        
        memoryCache.clear();
        
        log.info("聊天记忆提供器已关闭");
    }

    /**
     * 创建聊天记忆包装器
     */
    private ChatMemoryWrapper createChatMemoryWrapper(String conversationId) {
        log.debug("为会话创建记忆包装器: {}", conversationId);
        
        // 检查缓存大小限制
        if (memoryCache.size() >= maxCacheSize) {
            cleanupExpiredCache();
            
            // 如果清理后仍然超出限制，移除最旧的条目
            if (memoryCache.size() >= maxCacheSize) {
                String oldestKey = memoryCache.entrySet().stream()
                        .min(Map.Entry.comparingByValue(
                                (w1, w2) -> w1.getCreatedAt().compareTo(w2.getCreatedAt())))
                        .map(Map.Entry::getKey)
                        .orElse(null);
                
                if (oldestKey != null) {
                    memoryCache.remove(oldestKey);
                    log.debug("移除最旧的缓存条目: {}", oldestKey);
                }
            }
        }
        
        return new ChatMemoryWrapper(conversationId, elasticsearchChatMemory);
    }

    /**
     * 清理过期的缓存条目
     */
    private void cleanupExpiredCache() {
        log.debug("开始清理过期的记忆缓存");
        
        int initialSize = memoryCache.size();
        
        memoryCache.entrySet().removeIf(entry -> {
            ChatMemoryWrapper wrapper = entry.getValue();
            boolean expired = wrapper.isExpired(cacheExpireMinutes);
            if (expired) {
                log.debug("移除过期的缓存条目: {}", entry.getKey());
            }
            return expired;
        });
        
        int removedCount = initialSize - memoryCache.size();
        if (removedCount > 0) {
            log.info("清理了 {} 个过期的记忆缓存条目", removedCount);
        }
    }

    /**
     * 聊天记忆包装器类
     */
    private static class ChatMemoryWrapper {
        private final String conversationId;
        private final ChatMemory chatMemory;
        private final LocalDateTime createdAt;
        private volatile LocalDateTime lastAccessedAt;

        public ChatMemoryWrapper(String conversationId, ElasticsearchChatMemory elasticsearchChatMemory) {
            this.conversationId = conversationId;
            this.chatMemory = new ConversationScopedChatMemory(conversationId, elasticsearchChatMemory);
            this.createdAt = LocalDateTime.now();
            this.lastAccessedAt = LocalDateTime.now();
        }

        public ChatMemory getChatMemory() {
            this.lastAccessedAt = LocalDateTime.now();
            return chatMemory;
        }

        public LocalDateTime getCreatedAt() {
            return createdAt;
        }

        public LocalDateTime getLastAccessedAt() {
            return lastAccessedAt;
        }

        public boolean isExpired(int expireMinutes) {
            return lastAccessedAt.isBefore(LocalDateTime.now().minusMinutes(expireMinutes));
        }
    }

    /**
     * 会话范围的聊天记忆实现
     */
    private static class ConversationScopedChatMemory implements ChatMemory {
        private final String conversationId;
        private final ElasticsearchChatMemory elasticsearchChatMemory;

        public ConversationScopedChatMemory(String conversationId, ElasticsearchChatMemory elasticsearchChatMemory) {
            this.conversationId = conversationId;
            this.elasticsearchChatMemory = elasticsearchChatMemory;
        }

        @Override
        public void add(String conversationId, java.util.List<org.springframework.ai.chat.messages.Message> messages) {
            // 使用包装器的conversationId，忽略传入的conversationId
            elasticsearchChatMemory.add(this.conversationId, messages);
        }

        @Override
        public java.util.List<org.springframework.ai.chat.messages.Message> get(String conversationId) {
            // 使用包装器的conversationId，忽略传入的conversationId
            return elasticsearchChatMemory.get(this.conversationId);
        }

        public java.util.List<org.springframework.ai.chat.messages.Message> get(String conversationId, int lastN) {
            // 使用包装器的conversationId，忽略传入的conversationId
            return elasticsearchChatMemory.get(this.conversationId, lastN);
        }

        @Override
        public void clear(String conversationId) {
            // 使用包装器的conversationId，忽略传入的conversationId
            elasticsearchChatMemory.clear(this.conversationId);
        }
    }

    /**
     * 缓存统计信息类
     */
    public static class CacheStats {
        private int totalCached;
        private int activeCached;
        private int expiredCached;
        private int maxCacheSize;
        private int cacheExpireMinutes;

        public static CacheStatsBuilder builder() {
            return new CacheStatsBuilder();
        }

        // Getters and setters
        public int getTotalCached() { return totalCached; }
        public void setTotalCached(int totalCached) { this.totalCached = totalCached; }
        
        public int getActiveCached() { return activeCached; }
        public void setActiveCached(int activeCached) { this.activeCached = activeCached; }
        
        public int getExpiredCached() { return expiredCached; }
        public void setExpiredCached(int expiredCached) { this.expiredCached = expiredCached; }
        
        public int getMaxCacheSize() { return maxCacheSize; }
        public void setMaxCacheSize(int maxCacheSize) { this.maxCacheSize = maxCacheSize; }
        
        public int getCacheExpireMinutes() { return cacheExpireMinutes; }
        public void setCacheExpireMinutes(int cacheExpireMinutes) { this.cacheExpireMinutes = cacheExpireMinutes; }

        public static class CacheStatsBuilder {
            private int totalCached;
            private int activeCached;
            private int expiredCached;
            private int maxCacheSize;
            private int cacheExpireMinutes;

            public CacheStatsBuilder totalCached(int totalCached) {
                this.totalCached = totalCached;
                return this;
            }

            public CacheStatsBuilder activeCached(int activeCached) {
                this.activeCached = activeCached;
                return this;
            }

            public CacheStatsBuilder expiredCached(int expiredCached) {
                this.expiredCached = expiredCached;
                return this;
            }

            public CacheStatsBuilder maxCacheSize(int maxCacheSize) {
                this.maxCacheSize = maxCacheSize;
                return this;
            }

            public CacheStatsBuilder cacheExpireMinutes(int cacheExpireMinutes) {
                this.cacheExpireMinutes = cacheExpireMinutes;
                return this;
            }

            public CacheStats build() {
                CacheStats stats = new CacheStats();
                stats.setTotalCached(this.totalCached);
                stats.setActiveCached(this.activeCached);
                stats.setExpiredCached(this.expiredCached);
                stats.setMaxCacheSize(this.maxCacheSize);
                stats.setCacheExpireMinutes(this.cacheExpireMinutes);
                return stats;
            }
        }
    }

    /**
     * 提供器状态类
     */
    public static class ProviderStatus {
        private boolean healthy;
        private CacheStats cacheStats;
        private boolean autoCleanupEnabled;
        private int cleanupIntervalMinutes;
        private LocalDateTime lastCleanupTime;

        public static ProviderStatusBuilder builder() {
            return new ProviderStatusBuilder();
        }

        // Getters and setters
        public boolean isHealthy() { return healthy; }
        public void setHealthy(boolean healthy) { this.healthy = healthy; }
        
        public CacheStats getCacheStats() { return cacheStats; }
        public void setCacheStats(CacheStats cacheStats) { this.cacheStats = cacheStats; }
        
        public boolean isAutoCleanupEnabled() { return autoCleanupEnabled; }
        public void setAutoCleanupEnabled(boolean autoCleanupEnabled) { this.autoCleanupEnabled = autoCleanupEnabled; }
        
        public int getCleanupIntervalMinutes() { return cleanupIntervalMinutes; }
        public void setCleanupIntervalMinutes(int cleanupIntervalMinutes) { this.cleanupIntervalMinutes = cleanupIntervalMinutes; }
        
        public LocalDateTime getLastCleanupTime() { return lastCleanupTime; }
        public void setLastCleanupTime(LocalDateTime lastCleanupTime) { this.lastCleanupTime = lastCleanupTime; }

        public static class ProviderStatusBuilder {
            private boolean healthy;
            private CacheStats cacheStats;
            private boolean autoCleanupEnabled;
            private int cleanupIntervalMinutes;
            private LocalDateTime lastCleanupTime;

            public ProviderStatusBuilder healthy(boolean healthy) {
                this.healthy = healthy;
                return this;
            }

            public ProviderStatusBuilder cacheStats(CacheStats cacheStats) {
                this.cacheStats = cacheStats;
                return this;
            }

            public ProviderStatusBuilder autoCleanupEnabled(boolean autoCleanupEnabled) {
                this.autoCleanupEnabled = autoCleanupEnabled;
                return this;
            }

            public ProviderStatusBuilder cleanupIntervalMinutes(int cleanupIntervalMinutes) {
                this.cleanupIntervalMinutes = cleanupIntervalMinutes;
                return this;
            }

            public ProviderStatusBuilder lastCleanupTime(LocalDateTime lastCleanupTime) {
                this.lastCleanupTime = lastCleanupTime;
                return this;
            }

            public ProviderStatus build() {
                ProviderStatus status = new ProviderStatus();
                status.setHealthy(this.healthy);
                status.setCacheStats(this.cacheStats);
                status.setAutoCleanupEnabled(this.autoCleanupEnabled);
                status.setCleanupIntervalMinutes(this.cleanupIntervalMinutes);
                status.setLastCleanupTime(this.lastCleanupTime);
                return status;
            }
        }
    }
}