package cn.hehouhui.example.rag.context.persistence.model;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 工作记忆数据模型
 * 用于存储短期、高频访问的上下文信息
 * 
 * @author HeHui
 * @date 2025-01-15
 */
public class WorkingMemoryData {
    private String id;
    private String userId;
    private String conversationId;
    private String contextType; // query, response, intermediate
    private String content;
    private Map<String, Object> metadata;
    private LocalDateTime createdTime;
    private LocalDateTime lastAccessTime;
    private int accessCount;
    private double relevanceScore;
    
    // 构造器
    public WorkingMemoryData() {
        this.createdTime = LocalDateTime.now();
        this.lastAccessTime = LocalDateTime.now();
        this.accessCount = 1;
        this.metadata = new HashMap<>();
    }
    
    public WorkingMemoryData(String userId, String conversationId, String contextType, String content) {
        this();
        this.id = UUID.randomUUID().toString();
        this.userId = userId;
        this.conversationId = conversationId;
        this.contextType = contextType;
        this.content = content;
    }
    
    // Getters and Setters
    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    
    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
    
    public String getConversationId() { return conversationId; }
    public void setConversationId(String conversationId) { this.conversationId = conversationId; }
    
    public String getContextType() { return contextType; }
    public void setContextType(String contextType) { this.contextType = contextType; }
    
    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }
    
    public Map<String, Object> getMetadata() { return metadata; }
    public void setMetadata(Map<String, Object> metadata) { this.metadata = metadata; }
    
    public LocalDateTime getCreatedTime() { return createdTime; }
    public void setCreatedTime(LocalDateTime createdTime) { this.createdTime = createdTime; }
    
    public LocalDateTime getLastAccessTime() { return lastAccessTime; }
    public void setLastAccessTime(LocalDateTime lastAccessTime) { this.lastAccessTime = lastAccessTime; }
    
    public int getAccessCount() { return accessCount; }
    public void setAccessCount(int accessCount) { this.accessCount = accessCount; }
    
    public double getRelevanceScore() { return relevanceScore; }
    public void setRelevanceScore(double relevanceScore) { this.relevanceScore = relevanceScore; }
    
    public void incrementAccessCount() {
        this.accessCount++;
        this.lastAccessTime = LocalDateTime.now();
    }
}