package cn.hehouhui.example.rag.context.persistence.model;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 情节记忆数据模型
 * 用于存储结构化的对话历史和用户行为记录
 * 
 * @author HeHui
 * @date 2025-01-15
 */
public class EpisodicMemoryData {
    private String id;
    private String userId;
    private String conversationId;
    private String episodeType; // conversation_turn, user_action, system_event
    private String content;
    private Map<String, Object> metadata;
    private LocalDateTime createdTime;
    private LocalDateTime lastAccessTime;
    private int accessCount;
    private double importanceScore;
    
    // 构造器
    public EpisodicMemoryData() {
        this.createdTime = LocalDateTime.now();
        this.lastAccessTime = LocalDateTime.now();
        this.accessCount = 1;
        this.metadata = new HashMap<>();
        this.importanceScore = 0.0;
    }
    
    public EpisodicMemoryData(String userId, String conversationId, String episodeType, String content) {
        this();
        this.id = UUID.randomUUID().toString();
        this.userId = userId;
        this.conversationId = conversationId;
        this.episodeType = episodeType;
        this.content = content;
    }
    
    // Getters and Setters
    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    
    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
    
    public String getConversationId() { return conversationId; }
    public void setConversationId(String conversationId) { this.conversationId = conversationId; }
    
    public String getEpisodeType() { return episodeType; }
    public void setEpisodeType(String episodeType) { this.episodeType = episodeType; }
    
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
    
    public double getImportanceScore() { return importanceScore; }
    public void setImportanceScore(double importanceScore) { this.importanceScore = importanceScore; }
    
    public void incrementAccessCount() {
        this.accessCount++;
        this.lastAccessTime = LocalDateTime.now();
    }
    
    public void updateImportanceScore(double score) {
        this.importanceScore = score;
        this.lastAccessTime = LocalDateTime.now();
    }
}