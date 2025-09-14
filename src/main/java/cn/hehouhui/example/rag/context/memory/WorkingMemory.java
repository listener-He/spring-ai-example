package cn.hehouhui.example.rag.context.memory;

import cn.hehouhui.example.rag.context.persistence.ContextPersistenceManager;
import cn.hehouhui.example.rag.context.persistence.model.WorkingMemoryData;
import org.springframework.ai.document.Document;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * 工作记忆
 * 存储当前活跃的短期信息，包括当前查询、检索文档和临时上下文
 * 基于上下文工程理论中的工作记忆模型实现
 * 支持持久化存储以适应生产环境
 * 
 * @author HeHui
 * @date 2025-01-15
 */
@Component
public class WorkingMemory {
    
    private final String conversationId;
    private LocalDateTime lastUpdated;
    
    @Autowired
    private ContextPersistenceManager persistenceManager;
    
    public WorkingMemory(String conversationId) {
        this.conversationId = conversationId;
        this.lastUpdated = LocalDateTime.now();
    }
    
    public WorkingMemory(String conversationId, ContextPersistenceManager persistenceManager) {
        this.conversationId = conversationId;
        this.persistenceManager = persistenceManager;
        this.lastUpdated = LocalDateTime.now();
    }
    
    /**
     * 创建空的工作记忆
     */
    public static WorkingMemory empty(String conversationId) {
        return new WorkingMemory(conversationId);
    }
    
    /**
     * 添加当前查询
     */
    public void addCurrentQuery(String query) {
        addCurrentQuery(query, null, null);
    }
    
    /**
     * 添加当前查询（支持持久化）
     */
    public void addCurrentQuery(String query, String userId, String conversationId) {
        this.lastUpdated = LocalDateTime.now();
        
        // 直接持久化存储，不使用内存缓存
         if (userId != null && conversationId != null && persistenceManager != null) {
             try {
                 WorkingMemoryData data = new WorkingMemoryData(userId, conversationId, "currentQuery", query);
                 persistenceManager.saveWorkingMemory(userId, conversationId, data);
             } catch (Exception e) {
                 System.err.println("Failed to persist current query: " + e.getMessage());
             }
         }
    }
    
    /**
     * 添加检索到的文档
     */
    public void addRetrievedDocuments(List<Document> documents) {
        this.lastUpdated = LocalDateTime.now();
        // 基于持久化存储的简化实现
        // 实际应通过persistenceManager保存文档
    }
    
    /**
     * 添加临时上下文信息
     */
    public void addTemporaryContext(String key, Object value) {
        // 基于持久化存储的简化实现
        // 实际应通过persistenceManager保存临时上下文
    }
    
    /**
     * 添加临时上下文信息（支持持久化）
     */
    public void addTemporaryContext(String key, Object value, String userId, String conversationId) {
        this.lastUpdated = LocalDateTime.now();
        
        // 直接持久化存储，不使用内存缓存
         if (userId != null && conversationId != null && persistenceManager != null) {
             try {
                 String valueStr = value != null ? value.toString() : "";
                 WorkingMemoryData data = new WorkingMemoryData(userId, conversationId, "temporaryContext_" + key, valueStr);
                 
                 // 使用metadata存储额外信息
                 Map<String, Object> metadata = new HashMap<>();
                 metadata.put("contextKey", key);
                 metadata.put("contextValue", value);
                 metadata.put("timestamp", LocalDateTime.now());
                 data.setMetadata(metadata);
                 
                 persistenceManager.saveWorkingMemory(userId, conversationId, data);
             } catch (Exception e) {
                 System.err.println("Failed to persist temporary context: " + e.getMessage());
              }
          }
    }
    
    /**
     * 获取最相关的工作记忆内容
     */
    public List<WorkingMemoryItem> getMostRelevantItems(int count) {
        // 基于持久化存储的简化实现
        return new ArrayList<>(); // 实际应通过persistenceManager查询
    }
    
    /**
     * 估算token数量
     */
    public int getEstimatedTokens() {
        // 基于持久化存储的简化实现
        return 0; // 实际应通过persistenceManager查询
    }
    
    /**
     * 清理过期或低优先级的项目
     */
    public void cleanup() {
        // 基于持久化存储的简化实现
        // 实际应通过persistenceManager清理过期数据
    }
    
    /**
     * 获取工作记忆摘要
     */
    public String getSummary() {
        // 基于持久化存储的简化实现
        return "工作记忆摘要 - 使用持久化存储"; // 实际应通过persistenceManager查询
    }
    
    // ========== 私有方法 ==========
    
    private void addItem(WorkingMemoryItem item) {
        // 基于持久化存储的简化实现
        // 实际应通过persistenceManager保存项目
    }
    
    private int estimateTokenCount(String text) {
        // 简单的token估算：大约4个字符 = 1个token
        return text.length() / 4;
    }
    
    // ========== Getter/Setter ==========
    
    public String getConversationId() {
        return conversationId;
    }
    
    public String getCurrentQuery() {
        return null; // 实际应通过persistenceManager查询
    }
    
    public List<Document> getCurrentDocuments() {
        return new ArrayList<>(); // 实际应通过persistenceManager查询
    }
    
    public Map<String, Object> getTemporaryContext() {
        return new HashMap<>(); // 实际应通过persistenceManager查询
    }
    
    public LocalDateTime getLastUpdated() {
        return lastUpdated;
    }
    
    public int getSize() {
        return 0; // 实际应通过persistenceManager查询
    }
    
    public boolean isEmpty() {
        return true; // 实际应通过persistenceManager查询
    }
    
    /**
     * 工作记忆项目
     */
    public static class WorkingMemoryItem {
        private final ItemType type;
        private final String content;
        private final LocalDateTime timestamp;
        private final double priority;
        private Map<String, Object> metadata;
        
        public WorkingMemoryItem(ItemType type, String content, LocalDateTime timestamp, double priority) {
            this.type = type;
            this.content = content;
            this.timestamp = timestamp;
            this.priority = priority;
            this.metadata = new HashMap<>();
        }
        
        // Getters
        public ItemType getType() { return type; }
        public String getContent() { return content; }
        public LocalDateTime getTimestamp() { return timestamp; }
        public double getPriority() { return priority; }
        public Map<String, Object> getMetadata() { return metadata; }
        
        public void setMetadata(Map<String, Object> metadata) {
            this.metadata = metadata != null ? new HashMap<>(metadata) : new HashMap<>();
        }
        
        public enum ItemType {
            QUERY, DOCUMENT, CONTEXT, RESPONSE
        }
    }
}