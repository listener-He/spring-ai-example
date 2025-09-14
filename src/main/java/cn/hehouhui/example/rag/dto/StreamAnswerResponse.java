package cn.hehouhui.example.rag.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 流式答案响应DTO
 * 封装RAG系统的流式响应数据
 * 
 * @author HeHui
 * @date 2025-08-15
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "流式答案响应")
public class StreamAnswerResponse {
    
    // 手动添加builder方法，因为Lombok不工作
    public static StreamAnswerResponseBuilder builder() {
        return new StreamAnswerResponseBuilder();
    }

    /**
     * 会话ID
     */
    @Schema(description = "会话ID", example = "session_123456")
    private String sessionId;

    /**
     * 消息ID
     */
    @Schema(description = "消息ID", example = "msg_789")
    private String messageId;

    /**
     * 响应内容（增量或完整）
     */
    @Schema(description = "响应内容", example = "Spring AI是一个...")
    private String content;
    
    // 手动添加getter方法
    public String getContent() {
        return content;
    }

    /**
     * 响应类型
     */
    @Builder.Default
    @Schema(description = "响应类型", example = "CONTENT")
    private ResponseType type = ResponseType.CONTENT;
    
    // 手动添加getter方法
    public ResponseType getType() {
        return type;
    }

    /**
     * 是否为增量内容
     */
    @Builder.Default
    @Schema(description = "是否为增量内容", example = "true")
    private Boolean delta = true;

    /**
     * 是否完成
     */
    @Builder.Default
    @Schema(description = "是否完成", example = "false")
    private Boolean finished = false;

    /**
     * 是否出错
     */
    @Builder.Default
    @Schema(description = "是否出错", example = "false")
    private Boolean error = false;

    /**
     * 错误信息
     */
    @Schema(description = "错误信息")
    private String errorMessage;

    /**
     * 错误代码
     */
    @Schema(description = "错误代码")
    private String errorCode;

    /**
     * 检索到的文档信息
     */
    @Schema(description = "检索到的文档信息")
    private List<RetrievedDocument> retrievedDocuments;

    /**
     * 使用的模型信息
     */
    @Schema(description = "使用的模型信息")
    private ModelInfo modelInfo;

    /**
     * 性能统计信息
     */
    @Schema(description = "性能统计信息")
    private PerformanceStats performanceStats;

    /**
     * 扩展元数据
     */
    @Schema(description = "扩展元数据")
    private Map<String, Object> metadata;

    /**
     * 响应时间戳
     */
    @Builder.Default
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    @Schema(description = "响应时间戳")
    private LocalDateTime timestamp = LocalDateTime.now();

    /**
     * 序列号（用于流式响应排序）
     */
    @Schema(description = "序列号")
    private Long sequenceNumber;

    /**
     * 响应类型枚举
     */
    public enum ResponseType {
        /**
         * 内容响应
         */
        CONTENT,
        
        /**
         * 检索信息
         */
        RETRIEVAL,
        
        /**
         * 系统信息
         */
        SYSTEM,
        
        /**
         * 错误信息
         */
        ERROR,
        
        /**
         * 完成信号
         */
        FINISH,
        
        /**
         * 开始信号
         */
        START,
        
        /**
         * 性能统计
         */
        STATS
    }

    /**
     * 检索到的文档信息
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @Schema(description = "检索到的文档信息")
    public static class RetrievedDocument {
        
        // 手动添加builder方法，因为Lombok不工作
        public static RetrievedDocumentBuilder builder() {
            return new RetrievedDocumentBuilder();
        }
        
        /**
         * 文档ID
         */
        @Schema(description = "文档ID", example = "doc_123")
        private String documentId;
        
        /**
         * 文档标题
         */
        @Schema(description = "文档标题", example = "Spring AI介绍")
        private String title;
        
        /**
         * 文档内容片段
         */
        @Schema(description = "文档内容片段")
        private String content;
        
        /**
         * 相似度分数
         */
        @Schema(description = "相似度分数", example = "0.85")
        private Double score;
        
        /**
         * 文档来源
         */
        @Schema(description = "文档来源", example = "POSTGRESQL")
        private String source;
        
        /**
         * 文档元数据
         */
        @Schema(description = "文档元数据")
        private Map<String, Object> metadata;
    }

    /**
     * 模型信息
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @Schema(description = "模型信息")
    public static class ModelInfo {
        
        /**
         * 模型名称
         */
        @Schema(description = "模型名称", example = "gpt-3.5-turbo")
        private String modelName;
        
        /**
         * 模型版本
         */
        @Schema(description = "模型版本", example = "0613")
        private String modelVersion;
        
        /**
         * 提供商
         */
        @Schema(description = "提供商", example = "OpenAI")
        private String provider;
        
        /**
         * 使用的token数量
         */
        @Schema(description = "使用的token数量")
        private TokenUsage tokenUsage;
    }

    /**
     * Token使用情况
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @Schema(description = "Token使用情况")
    public static class TokenUsage {
        
        /**
         * 输入token数
         */
        @Schema(description = "输入token数", example = "150")
        private Integer promptTokens;
        
        /**
         * 输出token数
         */
        @Schema(description = "输出token数", example = "200")
        private Integer completionTokens;
        
        /**
         * 总token数
         */
        @Schema(description = "总token数", example = "350")
        private Integer totalTokens;
    }

    /**
     * 性能统计信息
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @Schema(description = "性能统计信息")
    public static class PerformanceStats {
        
        // 手动添加builder方法，因为Lombok不工作
        public static PerformanceStatsBuilder builder() {
            return new PerformanceStatsBuilder();
        }
        
        /**
         * 总处理时间（毫秒）
         */
        @Schema(description = "总处理时间（毫秒）", example = "1500")
        private Long totalTimeMs;
        
        /**
         * 检索时间（毫秒）
         */
        @Schema(description = "检索时间（毫秒）", example = "300")
        private Long retrievalTimeMs;
        
        /**
         * 生成时间（毫秒）
         */
        @Schema(description = "生成时间（毫秒）", example = "1200")
        private Long generationTimeMs;
        
        /**
         * 缓存命中
         */
        @Schema(description = "缓存命中", example = "true")
        private Boolean cacheHit;
        
        /**
         * 检索到的文档数量
         */
        @Schema(description = "检索到的文档数量", example = "5")
        private Integer retrievedDocumentCount;
        
        /**
         * 处理的字符数
         */
        @Schema(description = "处理的字符数", example = "1000")
        private Integer processedCharacters;

        // Manual getter methods for PerformanceStats
        public Long getTotalTimeMs() {
            return totalTimeMs;
        }

        public Long getRetrievalTimeMs() {
            return retrievalTimeMs;
        }

        public Long getGenerationTimeMs() {
            return generationTimeMs;
        }

        public Boolean getCacheHit() {
            return cacheHit;
        }

        public Integer getRetrievedDocumentCount() {
            return retrievedDocumentCount;
        }

        public Integer getProcessedCharacters() {
            return processedCharacters;
        }
    }

    // Manual PerformanceStatsBuilder class
    public static class PerformanceStatsBuilder {
        private Long totalTimeMs;
        private Long retrievalTimeMs;
        private Long generationTimeMs;
        private Boolean cacheHit;
        private Integer retrievedDocumentCount;
        private Integer processedCharacters;

        public PerformanceStatsBuilder totalTimeMs(Long totalTimeMs) {
            this.totalTimeMs = totalTimeMs;
            return this;
        }

        public PerformanceStatsBuilder retrievalTimeMs(Long retrievalTimeMs) {
            this.retrievalTimeMs = retrievalTimeMs;
            return this;
        }

        public PerformanceStatsBuilder generationTimeMs(Long generationTimeMs) {
            this.generationTimeMs = generationTimeMs;
            return this;
        }

        public PerformanceStatsBuilder cacheHit(Boolean cacheHit) {
            this.cacheHit = cacheHit;
            return this;
        }

        public PerformanceStatsBuilder retrievedDocumentCount(Integer retrievedDocumentCount) {
            this.retrievedDocumentCount = retrievedDocumentCount;
            return this;
        }

        public PerformanceStatsBuilder processedCharacters(Integer processedCharacters) {
            this.processedCharacters = processedCharacters;
            return this;
        }

        public PerformanceStats build() {
            PerformanceStats stats = new PerformanceStats();
            stats.totalTimeMs = this.totalTimeMs;
            stats.retrievalTimeMs = this.retrievalTimeMs;
            stats.generationTimeMs = this.generationTimeMs;
            stats.cacheHit = this.cacheHit;
            stats.retrievedDocumentCount = this.retrievedDocumentCount;
            stats.processedCharacters = this.processedCharacters;
            return stats;
        }
    }

    /**
     * 创建内容响应
     */
    public static StreamAnswerResponse content(String sessionId, String content, boolean delta) {
        return StreamAnswerResponse.builder()
                .sessionId(sessionId)
                .content(content)
                .type(ResponseType.CONTENT)
                .delta(delta)
                .finished(false)
                .error(false)
                .build();
    }

    /**
     * 创建检索信息响应
     */
    public static StreamAnswerResponse retrieval(String sessionId, List<RetrievedDocument> documents) {
        return StreamAnswerResponse.builder()
                .sessionId(sessionId)
                .type(ResponseType.RETRIEVAL)
                .retrievedDocuments(documents)
                .delta(false)
                .finished(false)
                .error(false)
                .build();
    }

    /**
     * 创建完成响应
     */
    public static StreamAnswerResponse finish(String sessionId, PerformanceStats stats) {
        return StreamAnswerResponse.builder()
                .sessionId(sessionId)
                .type(ResponseType.FINISH)
                .performanceStats(stats)
                .delta(false)
                .finished(true)
                .error(false)
                .build();
    }

    /**
     * 创建错误响应
     */
    public static StreamAnswerResponse error(String sessionId, String errorMessage, String errorCode) {
        return StreamAnswerResponse.builder()
                .sessionId(sessionId)
                .type(ResponseType.ERROR)
                .errorMessage(errorMessage)
                .errorCode(errorCode)
                .delta(false)
                .finished(true)
                .error(true)
                .build();
    }

    /**
     * 创建系统信息响应
     */
    public static StreamAnswerResponse system(String sessionId, String message) {
        return StreamAnswerResponse.builder()
                .sessionId(sessionId)
                .content(message)
                .type(ResponseType.SYSTEM)
                .delta(false)
                .finished(false)
                .error(false)
                .build();
    }

    /**
     * 创建开始响应
     */
    public static StreamAnswerResponse start(String sessionId, String messageId) {
        return StreamAnswerResponse.builder()
                .sessionId(sessionId)
                .messageId(messageId)
                .type(ResponseType.START)
                .delta(false)
                .finished(false)
                .error(false)
                .build();
    }

    /**
     * 获取简化信息（用于日志）
     */
    public String getSimpleInfo() {
        return String.format("StreamAnswerResponse{sessionId='%s', type=%s, contentLength=%d, finished=%s, error=%s}", 
                sessionId, type, content != null ? content.length() : 0, finished, error);
    }

    /**
     * 检查是否为有效响应
     */
    public boolean isValid() {
        return sessionId != null && type != null;
    }

    /**
     * 检查是否为最终响应
     */
    public boolean isFinalResponse() {
        return finished != null && finished;
    }

    /**
     * 检查是否包含内容
     */
    public boolean hasContent() {
        return content != null && !content.trim().isEmpty();
    }

    // Manual StreamAnswerResponseBuilder class
    public static class StreamAnswerResponseBuilder {
        private String sessionId;
        private String messageId;
        private String content;
        private ResponseType type = ResponseType.CONTENT;
        private Boolean delta = true;
        private Boolean finished = false;
        private Boolean error = false;
        private String errorMessage;
        private String errorCode;
        private List<RetrievedDocument> retrievedDocuments;
        private ModelInfo modelInfo;
        private PerformanceStats performanceStats;
        private Map<String, Object> metadata;
        private LocalDateTime timestamp = LocalDateTime.now();
        private Long sequenceNumber;

        public StreamAnswerResponseBuilder sessionId(String sessionId) {
            this.sessionId = sessionId;
            return this;
        }

        public StreamAnswerResponseBuilder messageId(String messageId) {
            this.messageId = messageId;
            return this;
        }

        public StreamAnswerResponseBuilder content(String content) {
            this.content = content;
            return this;
        }

        public StreamAnswerResponseBuilder type(ResponseType type) {
            this.type = type;
            return this;
        }

        public StreamAnswerResponseBuilder delta(Boolean delta) {
            this.delta = delta;
            return this;
        }

        public StreamAnswerResponseBuilder finished(Boolean finished) {
            this.finished = finished;
            return this;
        }

        public StreamAnswerResponseBuilder error(Boolean error) {
            this.error = error;
            return this;
        }

        public StreamAnswerResponseBuilder errorMessage(String errorMessage) {
            this.errorMessage = errorMessage;
            return this;
        }

        public StreamAnswerResponseBuilder errorCode(String errorCode) {
            this.errorCode = errorCode;
            return this;
        }

        public StreamAnswerResponseBuilder retrievedDocuments(List<RetrievedDocument> retrievedDocuments) {
            this.retrievedDocuments = retrievedDocuments;
            return this;
        }

        public StreamAnswerResponseBuilder modelInfo(ModelInfo modelInfo) {
            this.modelInfo = modelInfo;
            return this;
        }

        public StreamAnswerResponseBuilder performanceStats(PerformanceStats performanceStats) {
            this.performanceStats = performanceStats;
            return this;
        }

        public StreamAnswerResponseBuilder metadata(Map<String, Object> metadata) {
            this.metadata = metadata;
            return this;
        }

        public StreamAnswerResponseBuilder timestamp(LocalDateTime timestamp) {
            this.timestamp = timestamp;
            return this;
        }

        public StreamAnswerResponseBuilder sequenceNumber(Long sequenceNumber) {
            this.sequenceNumber = sequenceNumber;
            return this;
        }

        public StreamAnswerResponse build() {
            StreamAnswerResponse response = new StreamAnswerResponse();
            response.sessionId = this.sessionId;
            response.messageId = this.messageId;
            response.content = this.content;
            response.type = this.type;
            response.delta = this.delta;
            response.finished = this.finished;
            response.error = this.error;
            response.errorMessage = this.errorMessage;
            response.errorCode = this.errorCode;
            response.retrievedDocuments = this.retrievedDocuments;
            response.modelInfo = this.modelInfo;
            response.performanceStats = this.performanceStats;
            response.metadata = this.metadata;
            response.timestamp = this.timestamp;
            response.sequenceNumber = this.sequenceNumber;
            return response;
        }
    }

    // Manual RetrievedDocumentBuilder class
    public static class RetrievedDocumentBuilder {
        private String documentId;
        private String title;
        private String content;
        private Double score;
        private String source;
        private Map<String, Object> metadata;

        public RetrievedDocumentBuilder documentId(String documentId) {
            this.documentId = documentId;
            return this;
        }

        public RetrievedDocumentBuilder title(String title) {
            this.title = title;
            return this;
        }

        public RetrievedDocumentBuilder content(String content) {
            this.content = content;
            return this;
        }

        public RetrievedDocumentBuilder score(Double score) {
            this.score = score;
            return this;
        }

        public RetrievedDocumentBuilder source(String source) {
            this.source = source;
            return this;
        }

        public RetrievedDocumentBuilder metadata(Map<String, Object> metadata) {
            this.metadata = metadata;
            return this;
        }

        public RetrievedDocument build() {
            RetrievedDocument document = new RetrievedDocument();
            document.documentId = this.documentId;
            document.title = this.title;
            document.content = this.content;
            document.score = this.score;
            document.source = this.source;
            document.metadata = this.metadata;
            return document;
        }
    }
}