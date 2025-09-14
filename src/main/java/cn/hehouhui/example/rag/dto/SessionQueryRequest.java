package cn.hehouhui.example.rag.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 会话查询请求DTO
 * 封装用户查询请求的所有参数
 * 
 * @author HeHui
 * @date 2025-08-15
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "会话查询请求")
public class SessionQueryRequest {

    /**
     * 会话ID，用于标识用户会话
     */
    @NotBlank(message = "会话ID不能为空")
    @Size(max = 64, message = "会话ID长度不能超过64个字符")
    @Schema(description = "会话ID", example = "session_123456", required = true)
    private String sessionId;

    /**
     * 用户查询内容
     */
    @NotBlank(message = "查询内容不能为空")
    @Size(max = 2000, message = "查询内容长度不能超过2000个字符")
    @Schema(description = "用户查询内容", example = "什么是Spring AI？", required = true)
    private String query;

    /**
     * 用户ID，可选
     */
    @Size(max = 64, message = "用户ID长度不能超过64个字符")
    @Schema(description = "用户ID", example = "user_123")
    private String userId;

    /**
     * 查询类型
     */
    @Builder.Default
    @Schema(description = "查询类型", example = "GENERAL", allowableValues = {"GENERAL", "TECHNICAL", "BUSINESS"})
    private QueryType queryType = QueryType.GENERAL;

    /**
     * 检索配置
     */
    @Builder.Default
    @Schema(description = "检索配置")
    private RetrievalConfig retrievalConfig = new RetrievalConfig();

    /**
     * 生成配置
     */
    @Builder.Default
    @Schema(description = "生成配置")
    private GenerationConfig generationConfig = new GenerationConfig();

    /**
     * 是否启用流式响应
     */
    @Builder.Default
    @Schema(description = "是否启用流式响应", example = "true")
    private Boolean streaming = true;

    /**
     * 是否启用会话记忆
     */
    @Builder.Default
    @Schema(description = "是否启用会话记忆", example = "true")
    private Boolean enableMemory = true;

    /**
     * 是否启用向量检索
     */
    @Builder.Default
    @Schema(description = "是否启用向量检索", example = "true")
    private Boolean enableRetrieval = true;

    /**
     * 扩展参数
     */
    @Schema(description = "扩展参数")
    private Map<String, Object> metadata;

    /**
     * 请求时间戳
     */
    @Builder.Default
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    @Schema(description = "请求时间戳")
    private LocalDateTime timestamp = LocalDateTime.now();

    /**
     * 查询类型枚举
     */
    public enum QueryType {
        /**
         * 通用查询
         */
        GENERAL,
        
        /**
         * 技术查询
         */
        TECHNICAL,
        
        /**
         * 业务查询
         */
        BUSINESS
    }

    /**
     * 检索配置
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(description = "检索配置")
    public static class RetrievalConfig {
        
        /**
         * 检索数量
         */
        @Builder.Default
        @Schema(description = "检索数量", example = "5")
        private Integer topK = 5;
        
        /**
         * 相似度阈值
         */
        @Builder.Default
        @Schema(description = "相似度阈值", example = "0.7")
        private Double similarityThreshold = 0.7;
        
        /**
         * 是否启用查询扩展
         */
        @Builder.Default
        @Schema(description = "是否启用查询扩展", example = "true")
        private Boolean enableQueryExpansion = true;
        
        /**
         * 是否启用查询重写
         */
        @Builder.Default
        @Schema(description = "是否启用查询重写", example = "true")
        private Boolean enableQueryRewrite = true;
        
        /**
         * 检索超时时间（毫秒）
         */
        @Builder.Default
        @Schema(description = "检索超时时间（毫秒）", example = "5000")
        private Long timeoutMs = 5000L;
        
        /**
         * 向量存储类型
         */
        @Builder.Default
        @Schema(description = "向量存储类型", example = "POSTGRESQL", allowableValues = {"POSTGRESQL", "ELASTICSEARCH", "BOTH"})
        private VectorStoreType vectorStoreType = VectorStoreType.BOTH;

        // Manual getter methods for RetrievalConfig
        public Integer getTopK() {
            return topK;
        }

        public Double getSimilarityThreshold() {
            return similarityThreshold;
        }

        public Boolean getEnableQueryExpansion() {
            return enableQueryExpansion;
        }

        public Boolean getEnableQueryRewrite() {
            return enableQueryRewrite;
        }

        public Long getTimeoutMs() {
            return timeoutMs;
        }

        public VectorStoreType getVectorStoreType() {
            return vectorStoreType;
        }
    }

    /**
     * 生成配置
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(description = "生成配置")
    public static class GenerationConfig {
        
        // 移除builder方法，因为Lombok不工作
        
        /**
         * 最大生成长度
         */
        @Builder.Default
        @Schema(description = "最大生成长度", example = "1000")
        private Integer maxTokens = 1000;
        

        
        /**
         * 温度参数
         */
        @Builder.Default
        @Schema(description = "温度参数", example = "0.7")
        private Double temperature = 0.7;
        

        
        /**
         * Top-p参数
         */
        @Builder.Default
        @Schema(description = "Top-p参数", example = "0.9")
        private Double topP = 0.9;
        

        
        /**
         * 是否启用安全过滤
         */
        @Builder.Default
        @Schema(description = "是否启用安全过滤", example = "true")
        private Boolean enableSafetyFilter = true;
        
        /**
         * 响应语言
         */
        @Builder.Default
        @Schema(description = "响应语言", example = "zh-CN")
        private String language = "zh-CN";
        
        /**
         * 响应格式
         */
        @Builder.Default
        @Schema(description = "响应格式", example = "MARKDOWN", allowableValues = {"TEXT", "MARKDOWN", "JSON"})
        private ResponseFormat responseFormat = ResponseFormat.MARKDOWN;

        // Manual getter methods for GenerationConfig
        public Integer getMaxTokens() {
            return maxTokens;
        }

        public Double getTemperature() {
            return temperature;
        }

        public Double getTopP() {
            return topP;
        }

        public Boolean getEnableSafetyFilter() {
            return enableSafetyFilter;
        }

        public String getLanguage() {
            return language;
        }

        public ResponseFormat getResponseFormat() {
            return responseFormat;
        }
    }

    /**
     * 向量存储类型枚举
     */
    public enum VectorStoreType {
        /**
         * PostgreSQL向量存储
         */
        POSTGRESQL,
        
        /**
         * Elasticsearch向量存储
         */
        ELASTICSEARCH,
        
        /**
         * 同时使用两种存储
         */
        BOTH
    }

    /**
     * 响应格式枚举
     */
    public enum ResponseFormat {
        /**
         * 纯文本
         */
        TEXT,
        
        /**
         * Markdown格式
         */
        MARKDOWN,
        
        /**
         * JSON格式
         */
        JSON
    }

    /**
     * 验证请求参数
     */
    public void validate() {
        if (retrievalConfig != null) {
            if (retrievalConfig.getTopK() != null && retrievalConfig.getTopK() <= 0) {
                throw new IllegalArgumentException("检索数量必须大于0");
            }
            if (retrievalConfig.getSimilarityThreshold() != null && 
                (retrievalConfig.getSimilarityThreshold() < 0 || retrievalConfig.getSimilarityThreshold() > 1)) {
                throw new IllegalArgumentException("相似度阈值必须在0-1之间");
            }
        }
        
        if (generationConfig != null) {
            if (generationConfig.getMaxTokens() != null && generationConfig.getMaxTokens() <= 0) {
                throw new IllegalArgumentException("最大生成长度必须大于0");
            }
            if (generationConfig.getTemperature() != null && 
                (generationConfig.getTemperature() < 0 || generationConfig.getTemperature() > 2)) {
                throw new IllegalArgumentException("温度参数必须在0-2之间");
            }
            if (generationConfig.getTopP() != null && 
                (generationConfig.getTopP() < 0 || generationConfig.getTopP() > 1)) {
                throw new IllegalArgumentException("Top-p参数必须在0-1之间");
            }
        }
    }

    /**
     * 获取简化的查询信息（用于日志）
     */
    public String getSimpleInfo() {
        return String.format("SessionQueryRequest{sessionId='%s', queryLength=%d, userId='%s', type=%s}", 
                sessionId, query != null ? query.length() : 0, userId, queryType);
    }

    // Manual getter methods since Lombok is not working
    public String getSessionId() {
        return sessionId;
    }

    public String getQuery() {
        return query;
    }

    public String getUserId() {
        return userId;
    }

    public QueryType getQueryType() {
        return queryType;
    }

    public RetrievalConfig getRetrievalConfig() {
        return retrievalConfig;
    }

    public GenerationConfig getGenerationConfig() {
        return generationConfig;
    }

    public Boolean getStreaming() {
        return streaming;
    }

    public Boolean getEnableMemory() {
        return enableMemory;
    }

    public Boolean getEnableRetrieval() {
        return enableRetrieval;
    }

    public Map<String, Object> getMetadata() {
        return metadata;
    }

    public LocalDateTime getTimestamp() {
        return timestamp;
    }

}