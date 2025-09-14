package cn.hehouhui.example.rag.memory;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.elasticsearch.client.elc.ElasticsearchTemplate;
import org.springframework.data.elasticsearch.core.SearchHit;
import org.springframework.data.elasticsearch.core.SearchHits;
import org.springframework.data.elasticsearch.core.query.Criteria;
import org.springframework.data.elasticsearch.core.query.CriteriaQuery;
import org.springframework.data.elasticsearch.core.query.Query;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 基于Elasticsearch的聊天记忆实现
 * 提供会话消息的持久化存储和检索功能
 * 
 * @author HeHui
 * @date 2025-08-15
 */
@Component
public class ElasticsearchChatMemory implements ChatMemory {
    
    private static final Logger log = LoggerFactory.getLogger(ElasticsearchChatMemory.class);

    private final ElasticsearchTemplate elasticsearchTemplate;
    private final ObjectMapper objectMapper;

    public ElasticsearchChatMemory(ElasticsearchTemplate elasticsearchTemplate, ObjectMapper objectMapper) {
        this.elasticsearchTemplate = elasticsearchTemplate;
        this.objectMapper = objectMapper;
    }

    @Value("${rag.memory.elasticsearch.index-name:chat_memory}")
    private String indexName;

    @Value("${rag.memory.max-messages-per-session:100}")
    private int maxMessagesPerSession;

    @Value("${rag.memory.retention-days:30}")
    private int retentionDays;

    @Value("${rag.memory.enable-compression:true}")
    private boolean enableCompression;

    /**
     * 添加消息到会话记忆
     */
    @Override
    public void add(String conversationId, List<Message> messages) {
        if (messages == null || messages.isEmpty()) {
            log.warn("尝试添加空消息列表到会话: {}", conversationId);
            return;
        }

        log.debug("添加 {} 条消息到会话: {}", messages.size(), conversationId);
        
        try {
            List<ChatMemoryDocument> documents = messages.stream()
                    .map(message -> createChatMemoryDocument(conversationId, message))
                    .collect(Collectors.toList());

            // 批量保存文档
            for (ChatMemoryDocument document : documents) {
                elasticsearchTemplate.save(document);
            }

            // 检查并清理超出限制的消息
            cleanupExcessMessages(conversationId);
            
            log.debug("成功添加消息到会话: {}", conversationId);
            
        } catch (Exception e) {
            log.error("添加消息到会话记忆失败: conversationId={}, error={}", 
                    conversationId, e.getMessage(), e);
            throw new RuntimeException("Failed to add messages to chat memory", e);
        }
    }

    /**
     * 获取会话记忆中的所有消息
     */
    @Override
    public List<Message> get(String conversationId) {
        log.debug("获取会话所有记忆: conversationId={}", conversationId);
        
        try {
            // 构建查询条件
            Criteria criteria = Criteria.where("conversationId").is(conversationId)
                    .and("createdAt").greaterThan(LocalDateTime.now().minusDays(retentionDays));
            
            Query query = new CriteriaQuery(criteria)
                    .addSort(org.springframework.data.domain.Sort.by(
                            org.springframework.data.domain.Sort.Direction.ASC, "createdAt"));

            SearchHits<ChatMemoryDocument> searchHits = elasticsearchTemplate.search(query, ChatMemoryDocument.class);
            
            List<Message> messages = searchHits.getSearchHits().stream()
                    .map(SearchHit::getContent)
                    .map(this::convertToMessage)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toList());

            log.debug("获取到 {} 条会话记忆消息", messages.size());
            return messages;
            
        } catch (Exception e) {
            log.error("获取会话记忆失败: conversationId={}, error={}", 
                    conversationId, e.getMessage(), e);
            return Collections.emptyList();
        }
    }

    /**
     * 获取会话记忆中的最近N条消息
     */
    public List<Message> get(String conversationId, int lastN) {
        log.debug("获取会话记忆: conversationId={}, lastN={}", conversationId, lastN);
        
        try {
            // 构建查询条件
            Criteria criteria = Criteria.where("conversationId").is(conversationId)
                    .and("createdAt").greaterThan(LocalDateTime.now().minusDays(retentionDays));
            
            Query query = new CriteriaQuery(criteria)
                    .addSort(org.springframework.data.domain.Sort.by(
                            org.springframework.data.domain.Sort.Direction.DESC, "createdAt"))
                    .setPageable(org.springframework.data.domain.PageRequest.of(0, lastN));

            SearchHits<ChatMemoryDocument> searchHits = elasticsearchTemplate.search(query, ChatMemoryDocument.class);
            
            List<Message> messages = searchHits.getSearchHits().stream()
                    .map(SearchHit::getContent)
                    .sorted(Comparator.comparing(ChatMemoryDocument::getCreatedAt))
                    .map(this::convertToMessage)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toList());

            log.debug("获取到 {} 条会话记忆消息", messages.size());
            return messages;
            
        } catch (Exception e) {
            log.error("获取会话记忆失败: conversationId={}, error={}", 
                    conversationId, e.getMessage(), e);
            return Collections.emptyList();
        }
    }

    /**
     * 清除指定会话的记忆
     */
    @Override
    public void clear(String conversationId) {
        log.info("清除会话记忆: {}", conversationId);
        
        try {
            Criteria criteria = Criteria.where("conversationId").is(conversationId);
            Query query = new CriteriaQuery(criteria);
            
            elasticsearchTemplate.delete(query, ChatMemoryDocument.class);
            
            log.info("成功清除会话记忆: {}", conversationId);
            
        } catch (Exception e) {
            log.error("清除会话记忆失败: conversationId={}, error={}", 
                    conversationId, e.getMessage(), e);
            throw new RuntimeException("Failed to clear chat memory", e);
        }
    }

    /**
     * 获取会话统计信息
     */
    public ChatMemoryStats getMemoryStats(String conversationId) {
        try {
            Criteria criteria = Criteria.where("conversationId").is(conversationId);
            Query query = new CriteriaQuery(criteria);
            
            SearchHits<ChatMemoryDocument> searchHits = elasticsearchTemplate.search(query, ChatMemoryDocument.class);
            
            List<ChatMemoryDocument> documents = searchHits.getSearchHits().stream()
                    .map(SearchHit::getContent)
                    .collect(Collectors.toList());

            return ChatMemoryStats.builder()
                    .conversationId(conversationId)
                    .totalMessages(documents.size())
                    .userMessages((int) documents.stream().filter(d -> "USER".equals(d.getMessageType())).count())
                    .assistantMessages((int) documents.stream().filter(d -> "ASSISTANT".equals(d.getMessageType())).count())
                    .systemMessages((int) documents.stream().filter(d -> "SYSTEM".equals(d.getMessageType())).count())
                    .firstMessageAt(documents.stream()
                            .map(ChatMemoryDocument::getCreatedAt)
                            .min(LocalDateTime::compareTo)
                            .orElse(null))
                    .lastMessageAt(documents.stream()
                            .map(ChatMemoryDocument::getCreatedAt)
                            .max(LocalDateTime::compareTo)
                            .orElse(null))
                    .totalTokens(documents.stream()
                            .mapToInt(d -> d.getTokenCount() != null ? d.getTokenCount() : 0)
                            .sum())
                    .build();
                    
        } catch (Exception e) {
            log.error("获取会话统计信息失败: conversationId={}, error={}", 
                    conversationId, e.getMessage(), e);
            return ChatMemoryStats.builder()
                    .conversationId(conversationId)
                    .totalMessages(0)
                    .build();
        }
    }

    /**
     * 搜索会话记忆
     */
    public List<Message> searchMemory(String conversationId, String searchText, int maxResults) {
        log.debug("搜索会话记忆: conversationId={}, searchText={}, maxResults={}", 
                conversationId, searchText, maxResults);
        
        try {
            Criteria criteria = Criteria.where("conversationId").is(conversationId)
                    .and("content").contains(searchText);
            
            Query query = new CriteriaQuery(criteria)
                    .addSort(org.springframework.data.domain.Sort.by(
                            org.springframework.data.domain.Sort.Direction.DESC, "createdAt"))
                    .setPageable(org.springframework.data.domain.PageRequest.of(0, maxResults));

            SearchHits<ChatMemoryDocument> searchHits = elasticsearchTemplate.search(query, ChatMemoryDocument.class);
            
            return searchHits.getSearchHits().stream()
                    .map(SearchHit::getContent)
                    .map(this::convertToMessage)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toList());
                    
        } catch (Exception e) {
            log.error("搜索会话记忆失败: conversationId={}, searchText={}, error={}", 
                    conversationId, searchText, e.getMessage(), e);
            return Collections.emptyList();
        }
    }

    /**
     * 清理过期的会话记忆
     */
    public void cleanupExpiredMemories() {
        log.info("开始清理过期的会话记忆，保留天数: {}", retentionDays);
        
        try {
            LocalDateTime cutoffDate = LocalDateTime.now().minusDays(retentionDays);
            
            Criteria criteria = Criteria.where("createdAt").lessThan(cutoffDate);
            Query query = new CriteriaQuery(criteria);
            
            var deleteResult = elasticsearchTemplate.delete(query, ChatMemoryDocument.class);
            long deletedCount = deleteResult.getDeleted();
            
            log.info("清理过期会话记忆完成，删除了 {} 条记录", deletedCount);
            
        } catch (Exception e) {
            log.error("清理过期会话记忆失败: {}", e.getMessage(), e);
        }
    }

    /**
     * 创建聊天记忆文档
     */
    private ChatMemoryDocument createChatMemoryDocument(String conversationId, Message message) {
        try {
            String content = message.getText();
            String compressedContent = enableCompression ? compressContent(content) : content;
            
            return ChatMemoryDocument.builder()
                    .id(UUID.randomUUID().toString())
                    .conversationId(conversationId)
                    .messageType(message.getMessageType().name())
                    .content(compressedContent)
                    .originalContent(content)
                    .tokenCount(estimateTokenCount(content))
                    .metadata(serializeMetadata(message.getMetadata()))
                    .compressed(enableCompression)
                    .createdAt(LocalDateTime.now())
                    .build();
                    
        } catch (Exception e) {
            log.error("创建聊天记忆文档失败: {}", e.getMessage(), e);
            throw new RuntimeException("Failed to create chat memory document", e);
        }
    }

    /**
     * 转换为Message对象
     */
    private Message convertToMessage(ChatMemoryDocument document) {
        try {
            String content = document.isCompressed() ? 
                    decompressContent(document.getContent()) : document.getContent();
            
            MessageType messageType = MessageType.valueOf(document.getMessageType());
            Map<String, Object> metadata = deserializeMetadata(document.getMetadata());
            
            return switch (messageType) {
                case USER -> new org.springframework.ai.chat.messages.UserMessage(content);
                case ASSISTANT -> new org.springframework.ai.chat.messages.AssistantMessage(content);
                case SYSTEM -> new org.springframework.ai.chat.messages.SystemMessage(content);
                default -> throw new IllegalArgumentException("Unsupported message type: " + messageType);
            };
            
        } catch (Exception e) {
            log.error("转换聊天记忆文档失败: documentId={}, error={}", 
                    document.getId(), e.getMessage(), e);
            return null;
        }
    }

    /**
     * 清理超出限制的消息
     */
    private void cleanupExcessMessages(String conversationId) {
        try {
            Criteria criteria = Criteria.where("conversationId").is(conversationId);
            Query countQuery = new CriteriaQuery(criteria);
            
            long totalMessages = elasticsearchTemplate.count(countQuery, ChatMemoryDocument.class);
            
            if (totalMessages > maxMessagesPerSession) {
                long messagesToDelete = totalMessages - maxMessagesPerSession;
                
                Query deleteQuery = new CriteriaQuery(criteria)
                        .addSort(org.springframework.data.domain.Sort.by(
                                org.springframework.data.domain.Sort.Direction.ASC, "createdAt"))
                        .setPageable(org.springframework.data.domain.PageRequest.of(0, (int) messagesToDelete));
                
                SearchHits<ChatMemoryDocument> toDelete = elasticsearchTemplate.search(deleteQuery, ChatMemoryDocument.class);
                
                for (SearchHit<ChatMemoryDocument> hit : toDelete.getSearchHits()) {
                    elasticsearchTemplate.delete(hit.getContent());
                }
                
                log.info("清理了 {} 条超出限制的消息，会话: {}", messagesToDelete, conversationId);
            }
            
        } catch (Exception e) {
            log.error("清理超出限制的消息失败: conversationId={}, error={}", 
                    conversationId, e.getMessage(), e);
        }
    }

    /**
     * 压缩内容
     * 
     * <p>对较长的内容进行压缩以节省存储空间。对于长度小于100字符的内容不进行压缩。
     * 使用Base64编码作为简单的压缩实现，在实际项目中可以替换为更高效的压缩算法。
     * 
     * @param content 待压缩的原始内容
     * @return 压缩后的内容，如果压缩失败则返回原始内容
     */
    private String compressContent(String content) {
        // 简单的压缩实现，实际项目中可以使用更高效的压缩算法
        if (content == null || content.length() < 100) {
            return content;
        }
        
        try {
            return java.util.Base64.getEncoder().encodeToString(
                    content.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (Exception e) {
            log.warn("内容压缩失败，使用原始内容: {}", e.getMessage());
            return content;
        }
    }

    /**
     * 解压缩内容
     * 
     * <p>将压缩过的内容进行解压缩还原为原始内容。
     * 如果解压缩过程中出现异常，则返回压缩前的内容。
     * 
     * @param compressedContent 压缩后的内容
     * @return 解压缩后的原始内容
     */
    private String decompressContent(String compressedContent) {
        try {
            byte[] decodedBytes = java.util.Base64.getDecoder().decode(compressedContent);
            return new String(decodedBytes, java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) {
            log.warn("内容解压缩失败，使用原始内容: {}", e.getMessage());
            return compressedContent;
        }
    }

    /**
     * 序列化元数据
     * 
     * <p>将元数据Map对象序列化为JSON字符串格式，便于存储。
     * 
     * @param metadata 待序列化的元数据Map对象
     * @return 序列化后的JSON字符串，如果序列化失败或元数据为空则返回null
     */
    private String serializeMetadata(Map<String, Object> metadata) {
        if (metadata == null || metadata.isEmpty()) {
            return null;
        }
        
        try {
            return objectMapper.writeValueAsString(metadata);
        } catch (JsonProcessingException e) {
            log.warn("元数据序列化失败: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 反序列化元数据
     * 
     * <p>将JSON格式的元数据字符串反序列化为Map对象。
     * 
     * @param metadataJson 待反序列化的JSON字符串
     * @return 反序列化后的元数据Map对象，如果反序列化失败则返回空Map
     */
    @SuppressWarnings("unchecked")
    private Map<String, Object> deserializeMetadata(String metadataJson) {
        if (metadataJson == null || metadataJson.trim().isEmpty()) {
            return new HashMap<>();
        }
        
        try {
            return objectMapper.readValue(metadataJson, Map.class);
        } catch (JsonProcessingException e) {
            log.warn("元数据反序列化失败: {}", e.getMessage());
            return new HashMap<>();
        }
    }

    /**
     * 估算token数量
     * 
     * <p>根据内容长度估算所需的token数量。采用简单的估算方式：
     * 平均每个token约4个字符。
     * 
     * @param content 待估算的内容
     * @return 估算的token数量
     */
    private Integer estimateTokenCount(String content) {
        if (content == null) {
            return 0;
        }
        // 简单估算：平均每个token约4个字符
        return content.length() / 4;
    }

    /**
     * 聊天记忆文档类
     */
    public static class ChatMemoryDocument {
        private String id;
        private String conversationId;
        private String messageType;
        private String content;
        private String originalContent;
        private Integer tokenCount;
        private String metadata;
        private boolean compressed;
        private LocalDateTime createdAt;

        // Builder pattern
        public static ChatMemoryDocumentBuilder builder() {
            return new ChatMemoryDocumentBuilder();
        }

        // Getters and setters
        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        
        public String getConversationId() { return conversationId; }
        public void setConversationId(String conversationId) { this.conversationId = conversationId; }
        
        public String getMessageType() { return messageType; }
        public void setMessageType(String messageType) { this.messageType = messageType; }
        
        public String getContent() { return content; }
        public void setContent(String content) { this.content = content; }
        
        public String getOriginalContent() { return originalContent; }
        public void setOriginalContent(String originalContent) { this.originalContent = originalContent; }
        
        public Integer getTokenCount() { return tokenCount; }
        public void setTokenCount(Integer tokenCount) { this.tokenCount = tokenCount; }
        
        public String getMetadata() { return metadata; }
        public void setMetadata(String metadata) { this.metadata = metadata; }
        
        public boolean isCompressed() { return compressed; }
        public void setCompressed(boolean compressed) { this.compressed = compressed; }
        
        public LocalDateTime getCreatedAt() { return createdAt; }
        public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

        public static class ChatMemoryDocumentBuilder {
            private String id;
            private String conversationId;
            private String messageType;
            private String content;
            private String originalContent;
            private Integer tokenCount;
            private String metadata;
            private boolean compressed;
            private LocalDateTime createdAt;

            public ChatMemoryDocumentBuilder id(String id) {
                this.id = id;
                return this;
            }

            public ChatMemoryDocumentBuilder conversationId(String conversationId) {
                this.conversationId = conversationId;
                return this;
            }

            public ChatMemoryDocumentBuilder messageType(String messageType) {
                this.messageType = messageType;
                return this;
            }

            public ChatMemoryDocumentBuilder content(String content) {
                this.content = content;
                return this;
            }

            public ChatMemoryDocumentBuilder originalContent(String originalContent) {
                this.originalContent = originalContent;
                return this;
            }

            public ChatMemoryDocumentBuilder tokenCount(Integer tokenCount) {
                this.tokenCount = tokenCount;
                return this;
            }

            public ChatMemoryDocumentBuilder metadata(String metadata) {
                this.metadata = metadata;
                return this;
            }

            public ChatMemoryDocumentBuilder compressed(boolean compressed) {
                this.compressed = compressed;
                return this;
            }

            public ChatMemoryDocumentBuilder createdAt(LocalDateTime createdAt) {
                this.createdAt = createdAt;
                return this;
            }

            public ChatMemoryDocument build() {
                ChatMemoryDocument document = new ChatMemoryDocument();
                document.setId(this.id);
                document.setConversationId(this.conversationId);
                document.setMessageType(this.messageType);
                document.setContent(this.content);
                document.setOriginalContent(this.originalContent);
                document.setTokenCount(this.tokenCount);
                document.setMetadata(this.metadata);
                document.setCompressed(this.compressed);
                document.setCreatedAt(this.createdAt);
                return document;
            }
        }
    }

    /**
     * 聊天记忆统计信息类
     */
    public static class ChatMemoryStats {
        private String conversationId;
        private int totalMessages;
        private int userMessages;
        private int assistantMessages;
        private int systemMessages;
        private LocalDateTime firstMessageAt;
        private LocalDateTime lastMessageAt;
        private int totalTokens;

        public static ChatMemoryStatsBuilder builder() {
            return new ChatMemoryStatsBuilder();
        }

        // Getters and setters
        public String getConversationId() { return conversationId; }
        public void setConversationId(String conversationId) { this.conversationId = conversationId; }
        
        public int getTotalMessages() { return totalMessages; }
        public void setTotalMessages(int totalMessages) { this.totalMessages = totalMessages; }
        
        public int getUserMessages() { return userMessages; }
        public void setUserMessages(int userMessages) { this.userMessages = userMessages; }
        
        public int getAssistantMessages() { return assistantMessages; }
        public void setAssistantMessages(int assistantMessages) { this.assistantMessages = assistantMessages; }
        
        public int getSystemMessages() { return systemMessages; }
        public void setSystemMessages(int systemMessages) { this.systemMessages = systemMessages; }
        
        public LocalDateTime getFirstMessageAt() { return firstMessageAt; }
        public void setFirstMessageAt(LocalDateTime firstMessageAt) { this.firstMessageAt = firstMessageAt; }
        
        public LocalDateTime getLastMessageAt() { return lastMessageAt; }
        public void setLastMessageAt(LocalDateTime lastMessageAt) { this.lastMessageAt = lastMessageAt; }
        
        public int getTotalTokens() { return totalTokens; }
        public void setTotalTokens(int totalTokens) { this.totalTokens = totalTokens; }

        public static class ChatMemoryStatsBuilder {
            private String conversationId;
            private int totalMessages;
            private int userMessages;
            private int assistantMessages;
            private int systemMessages;
            private LocalDateTime firstMessageAt;
            private LocalDateTime lastMessageAt;
            private int totalTokens;

            public ChatMemoryStatsBuilder conversationId(String conversationId) {
                this.conversationId = conversationId;
                return this;
            }

            public ChatMemoryStatsBuilder totalMessages(int totalMessages) {
                this.totalMessages = totalMessages;
                return this;
            }

            public ChatMemoryStatsBuilder userMessages(int userMessages) {
                this.userMessages = userMessages;
                return this;
            }

            public ChatMemoryStatsBuilder assistantMessages(int assistantMessages) {
                this.assistantMessages = assistantMessages;
                return this;
            }

            public ChatMemoryStatsBuilder systemMessages(int systemMessages) {
                this.systemMessages = systemMessages;
                return this;
            }

            public ChatMemoryStatsBuilder firstMessageAt(LocalDateTime firstMessageAt) {
                this.firstMessageAt = firstMessageAt;
                return this;
            }

            public ChatMemoryStatsBuilder lastMessageAt(LocalDateTime lastMessageAt) {
                this.lastMessageAt = lastMessageAt;
                return this;
            }

            public ChatMemoryStatsBuilder totalTokens(int totalTokens) {
                this.totalTokens = totalTokens;
                return this;
            }

            public ChatMemoryStats build() {
                ChatMemoryStats stats = new ChatMemoryStats();
                stats.setConversationId(this.conversationId);
                stats.setTotalMessages(this.totalMessages);
                stats.setUserMessages(this.userMessages);
                stats.setAssistantMessages(this.assistantMessages);
                stats.setSystemMessages(this.systemMessages);
                stats.setFirstMessageAt(this.firstMessageAt);
                stats.setLastMessageAt(this.lastMessageAt);
                stats.setTotalTokens(this.totalTokens);
                return stats;
            }
        }
    }
}