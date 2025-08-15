package cn.hehouhui.example.rag.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 模型配置服务
 * 管理AI模型的配置、切换和监控
 * 
 * @author HeHui
 * @date 2025-08-15
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ModelConfigService {

    private final ChatModel chatModel;

    private final EmbeddingModel embeddingModel;

    @Value("${spring.ai.openai.chat.model:gpt-3.5-turbo}")
    private String defaultChatModel;

    @Value("${spring.ai.openai.embedding.model:text-embedding-ada-002}")
    private String defaultEmbeddingModel;

    @Value("${rag.model.chat.temperature:0.7}")
    private double defaultTemperature;

    @Value("${rag.model.chat.max-tokens:1000}")
    private int defaultMaxTokens;

    @Value("${rag.model.chat.top-p:0.9}")
    private double defaultTopP;

    @Value("${rag.model.embedding.dimensions:1536}")
    private int embeddingDimensions;

    // 模型配置缓存
    private final Map<String, ModelConfiguration> modelConfigs = new ConcurrentHashMap<>();
    
    // 模型使用统计
    private final Map<String, ModelUsageStats> usageStats = new ConcurrentHashMap<>();

    /**
     * 获取聊天模型配置
     */
    public Mono<ModelConfiguration> getChatModelConfig(String modelName) {
        return Mono.fromCallable(() -> {
            String model = modelName != null ? modelName : defaultChatModel;
            
            return modelConfigs.computeIfAbsent(model, key -> {
                log.info("创建聊天模型配置: {}", key);
                return ModelConfiguration.builder()
                        .modelName(key)
                        .modelType(ModelType.CHAT)
                        .temperature(defaultTemperature)
                        .maxTokens(defaultMaxTokens)
                        .topP(defaultTopP)
                        .createdAt(LocalDateTime.now())
                        .build();
            });
        });
    }

    /**
     * 获取嵌入模型配置
     */
    public Mono<ModelConfiguration> getEmbeddingModelConfig(String modelName) {
        return Mono.fromCallable(() -> {
            String model = modelName != null ? modelName : defaultEmbeddingModel;
            
            return modelConfigs.computeIfAbsent(model, key -> {
                log.info("创建嵌入模型配置: {}", key);
                return ModelConfiguration.builder()
                        .modelName(key)
                        .modelType(ModelType.EMBEDDING)
                        .dimensions(embeddingDimensions)
                        .createdAt(LocalDateTime.now())
                        .build();
            });
        });
    }

    /**
     * 更新模型配置
     */
    public Mono<ModelConfiguration> updateModelConfig(String modelName, ModelConfiguration config) {
        return Mono.fromCallable(() -> {
            log.info("更新模型配置: {}", modelName);
            
            ModelConfiguration existingConfig = modelConfigs.get(modelName);
            if (existingConfig == null) {
                throw new IllegalArgumentException("模型配置不存在: " + modelName);
            }
            
            // 更新配置
            ModelConfiguration updatedConfig = existingConfig.toBuilder()
                    .temperature(config.getTemperature() != null ? config.getTemperature() : existingConfig.getTemperature())
                    .maxTokens(config.getMaxTokens() != null ? config.getMaxTokens() : existingConfig.getMaxTokens())
                    .topP(config.getTopP() != null ? config.getTopP() : existingConfig.getTopP())
                    .dimensions(config.getDimensions() != null ? config.getDimensions() : existingConfig.getDimensions())
                    .updatedAt(LocalDateTime.now())
                    .build();
            
            modelConfigs.put(modelName, updatedConfig);
            return updatedConfig;
        });
    }

    /**
     * 获取所有模型配置
     */
    public Mono<Map<String, ModelConfiguration>> getAllModelConfigs() {
        return Mono.fromCallable(() -> new HashMap<>(modelConfigs));
    }

    /**
     * 删除模型配置
     */
    public Mono<Boolean> deleteModelConfig(String modelName) {
        return Mono.fromCallable(() -> {
            log.info("删除模型配置: {}", modelName);
            
            if (modelName.equals(defaultChatModel) || modelName.equals(defaultEmbeddingModel)) {
                throw new IllegalArgumentException("不能删除默认模型配置: " + modelName);
            }
            
            ModelConfiguration removed = modelConfigs.remove(modelName);
            usageStats.remove(modelName);
            
            return removed != null;
        });
    }

    /**
     * 记录模型使用情况
     */
    public Mono<Void> recordModelUsage(String modelName, int inputTokens, int outputTokens, long responseTimeMs) {
        return Mono.fromRunnable(() -> {
            usageStats.compute(modelName, (key, stats) -> {
                if (stats == null) {
                    stats = new ModelUsageStats(modelName);
                }
                
                stats.incrementUsageCount();
                stats.addTokenUsage(inputTokens, outputTokens);
                stats.addResponseTime(responseTimeMs);
                stats.setLastUsedAt(LocalDateTime.now());
                
                return stats;
            });
            
            log.debug("记录模型使用: model={}, inputTokens={}, outputTokens={}, responseTime={}ms", 
                    modelName, inputTokens, outputTokens, responseTimeMs);
        });
    }

    /**
     * 获取模型使用统计
     */
    public Mono<ModelUsageStats> getModelUsageStats(String modelName) {
        return Mono.fromCallable(() -> {
            ModelUsageStats stats = usageStats.get(modelName);
            if (stats == null) {
                throw new IllegalArgumentException("模型使用统计不存在: " + modelName);
            }
            return stats.copy();
        });
    }

    /**
     * 获取所有模型使用统计
     */
    public Mono<Map<String, ModelUsageStats>> getAllModelUsageStats() {
        return Mono.fromCallable(() -> {
            Map<String, ModelUsageStats> result = new HashMap<>();
            usageStats.forEach((key, value) -> result.put(key, value.copy()));
            return result;
        });
    }

    /**
     * 重置模型使用统计
     */
    public Mono<Void> resetModelUsageStats(String modelName) {
        return Mono.fromRunnable(() -> {
            log.info("重置模型使用统计: {}", modelName);
            usageStats.remove(modelName);
        });
    }

    /**
     * 验证模型配置
     */
    public Mono<Boolean> validateModelConfig(ModelConfiguration config) {
        return Mono.fromCallable(() -> {
            if (config == null || config.getModelName() == null || config.getModelName().trim().isEmpty()) {
                return false;
            }
            
            if (config.getModelType() == ModelType.CHAT) {
                return config.getTemperature() != null && config.getTemperature() >= 0 && config.getTemperature() <= 2 &&
                       config.getMaxTokens() != null && config.getMaxTokens() > 0 &&
                       config.getTopP() != null && config.getTopP() >= 0 && config.getTopP() <= 1;
            } else if (config.getModelType() == ModelType.EMBEDDING) {
                return config.getDimensions() != null && config.getDimensions() > 0;
            }
            
            return false;
        });
    }

    /**
     * 获取推荐的模型配置
     */
    public Mono<ModelConfiguration> getRecommendedConfig(ModelType modelType, String useCase) {
        return Mono.fromCallable(() -> {
            log.info("获取推荐模型配置: type={}, useCase={}", modelType, useCase);
            
            if (modelType == ModelType.CHAT) {
                return switch (useCase.toLowerCase()) {
                    case "creative" -> ModelConfiguration.builder()
                            .modelName(defaultChatModel)
                            .modelType(ModelType.CHAT)
                            .temperature(1.0)
                            .maxTokens(1500)
                            .topP(0.9)
                            .build();
                    case "analytical" -> ModelConfiguration.builder()
                            .modelName(defaultChatModel)
                            .modelType(ModelType.CHAT)
                            .temperature(0.3)
                            .maxTokens(1000)
                            .topP(0.8)
                            .build();
                    case "balanced" -> ModelConfiguration.builder()
                            .modelName(defaultChatModel)
                            .modelType(ModelType.CHAT)
                            .temperature(0.7)
                            .maxTokens(1000)
                            .topP(0.9)
                            .build();
                    default -> getChatModelConfig(null).block();
                };
            } else {
                return getEmbeddingModelConfig(null).block();
            }
        });
    }

    /**
     * 健康检查
     */
    public Mono<Map<String, Object>> healthCheck() {
        return Mono.fromCallable(() -> {
            Map<String, Object> health = new HashMap<>();
            health.put("status", "UP");
            health.put("timestamp", LocalDateTime.now());
            health.put("service", "ModelConfigService");
            
            // 检查模型状态
            Map<String, Object> models = new HashMap<>();
            models.put("chatModel", Map.of(
                    "name", defaultChatModel,
                    "status", "UP",
                    "configCount", modelConfigs.size()
            ));
            models.put("embeddingModel", Map.of(
                    "name", defaultEmbeddingModel,
                    "status", "UP",
                    "dimensions", embeddingDimensions
            ));
            
            health.put("models", models);
            health.put("totalConfigs", modelConfigs.size());
            health.put("totalUsageStats", usageStats.size());
            
            return health;
        });
    }

    /**
     * 模型配置类
     */
    public static class ModelConfiguration {
        private String modelName;
        private ModelType modelType;
        private Double temperature;
        private Integer maxTokens;
        private Double topP;
        private Integer dimensions;
        private LocalDateTime createdAt;
        private LocalDateTime updatedAt;
        private Map<String, Object> metadata;

        // Builder pattern implementation
        public static ModelConfigurationBuilder builder() {
            return new ModelConfigurationBuilder();
        }

        public ModelConfigurationBuilder toBuilder() {
            return new ModelConfigurationBuilder()
                    .modelName(this.modelName)
                    .modelType(this.modelType)
                    .temperature(this.temperature)
                    .maxTokens(this.maxTokens)
                    .topP(this.topP)
                    .dimensions(this.dimensions)
                    .createdAt(this.createdAt)
                    .updatedAt(this.updatedAt)
                    .metadata(this.metadata);
        }

        // Getters and setters
        public String getModelName() { return modelName; }
        public void setModelName(String modelName) { this.modelName = modelName; }
        
        public ModelType getModelType() { return modelType; }
        public void setModelType(ModelType modelType) { this.modelType = modelType; }
        
        public Double getTemperature() { return temperature; }
        public void setTemperature(Double temperature) { this.temperature = temperature; }
        
        public Integer getMaxTokens() { return maxTokens; }
        public void setMaxTokens(Integer maxTokens) { this.maxTokens = maxTokens; }
        
        public Double getTopP() { return topP; }
        public void setTopP(Double topP) { this.topP = topP; }
        
        public Integer getDimensions() { return dimensions; }
        public void setDimensions(Integer dimensions) { this.dimensions = dimensions; }
        
        public LocalDateTime getCreatedAt() { return createdAt; }
        public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
        
        public LocalDateTime getUpdatedAt() { return updatedAt; }
        public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
        
        public Map<String, Object> getMetadata() { return metadata; }
        public void setMetadata(Map<String, Object> metadata) { this.metadata = metadata; }

        public static class ModelConfigurationBuilder {
            private String modelName;
            private ModelType modelType;
            private Double temperature;
            private Integer maxTokens;
            private Double topP;
            private Integer dimensions;
            private LocalDateTime createdAt;
            private LocalDateTime updatedAt;
            private Map<String, Object> metadata;

            public ModelConfigurationBuilder modelName(String modelName) {
                this.modelName = modelName;
                return this;
            }

            public ModelConfigurationBuilder modelType(ModelType modelType) {
                this.modelType = modelType;
                return this;
            }

            public ModelConfigurationBuilder temperature(Double temperature) {
                this.temperature = temperature;
                return this;
            }

            public ModelConfigurationBuilder maxTokens(Integer maxTokens) {
                this.maxTokens = maxTokens;
                return this;
            }

            public ModelConfigurationBuilder topP(Double topP) {
                this.topP = topP;
                return this;
            }

            public ModelConfigurationBuilder dimensions(Integer dimensions) {
                this.dimensions = dimensions;
                return this;
            }

            public ModelConfigurationBuilder createdAt(LocalDateTime createdAt) {
                this.createdAt = createdAt;
                return this;
            }

            public ModelConfigurationBuilder updatedAt(LocalDateTime updatedAt) {
                this.updatedAt = updatedAt;
                return this;
            }

            public ModelConfigurationBuilder metadata(Map<String, Object> metadata) {
                this.metadata = metadata;
                return this;
            }

            public ModelConfiguration build() {
                ModelConfiguration config = new ModelConfiguration();
                config.setModelName(this.modelName);
                config.setModelType(this.modelType);
                config.setTemperature(this.temperature);
                config.setMaxTokens(this.maxTokens);
                config.setTopP(this.topP);
                config.setDimensions(this.dimensions);
                config.setCreatedAt(this.createdAt);
                config.setUpdatedAt(this.updatedAt);
                config.setMetadata(this.metadata);
                return config;
            }
        }
    }

    /**
     * 模型使用统计类
     */
    public static class ModelUsageStats {
        private String modelName;
        private long usageCount;
        private long totalInputTokens;
        private long totalOutputTokens;
        private long totalResponseTimeMs;
        private double averageResponseTimeMs;
        private LocalDateTime firstUsedAt;
        private LocalDateTime lastUsedAt;

        public ModelUsageStats(String modelName) {
            this.modelName = modelName;
            this.firstUsedAt = LocalDateTime.now();
            this.lastUsedAt = LocalDateTime.now();
        }

        public void incrementUsageCount() {
            this.usageCount++;
        }

        public void addTokenUsage(int inputTokens, int outputTokens) {
            this.totalInputTokens += inputTokens;
            this.totalOutputTokens += outputTokens;
        }

        public void addResponseTime(long responseTimeMs) {
            this.totalResponseTimeMs += responseTimeMs;
            this.averageResponseTimeMs = (double) this.totalResponseTimeMs / this.usageCount;
        }

        public ModelUsageStats copy() {
            ModelUsageStats copy = new ModelUsageStats(this.modelName);
            copy.usageCount = this.usageCount;
            copy.totalInputTokens = this.totalInputTokens;
            copy.totalOutputTokens = this.totalOutputTokens;
            copy.totalResponseTimeMs = this.totalResponseTimeMs;
            copy.averageResponseTimeMs = this.averageResponseTimeMs;
            copy.firstUsedAt = this.firstUsedAt;
            copy.lastUsedAt = this.lastUsedAt;
            return copy;
        }

        // Getters and setters
        public String getModelName() { return modelName; }
        public long getUsageCount() { return usageCount; }
        public long getTotalInputTokens() { return totalInputTokens; }
        public long getTotalOutputTokens() { return totalOutputTokens; }
        public long getTotalResponseTimeMs() { return totalResponseTimeMs; }
        public double getAverageResponseTimeMs() { return averageResponseTimeMs; }
        public LocalDateTime getFirstUsedAt() { return firstUsedAt; }
        public LocalDateTime getLastUsedAt() { return lastUsedAt; }
        public void setLastUsedAt(LocalDateTime lastUsedAt) { this.lastUsedAt = lastUsedAt; }
    }

    /**
     * 模型类型枚举
     */
    public enum ModelType {
        CHAT,
        EMBEDDING
    }
}