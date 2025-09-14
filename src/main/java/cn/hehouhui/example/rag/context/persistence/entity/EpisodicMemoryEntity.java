package cn.hehouhui.example.rag.context.persistence.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 情节记忆JPA实体
 * 支持PostgreSQL、MySQL等多种关系型数据库
 * 使用通用的JPA实现，避免数据库特定的SQL
 * 
 * @author HeHui
 * @date 2025-09-14
 */
@Entity
@Table(name = "episodic_memory", indexes = {
    @Index(name = "idx_user_id", columnList = "userId"),
    @Index(name = "idx_conversation_id", columnList = "conversationId"),
    @Index(name = "idx_episode_type", columnList = "episodeType"),
    @Index(name = "idx_created_time", columnList = "createdTime"),
    @Index(name = "idx_user_conversation", columnList = "userId, conversationId"),
    @Index(name = "idx_importance_score", columnList = "importanceScore")
})
public class EpisodicMemoryEntity {
    
    @Id
    @Column(length = 36)
    private String id;
    
    @Column(name = "user_id", nullable = false, length = 64)
    private String userId;
    
    @Column(name = "conversation_id", nullable = false, length = 64)
    private String conversationId;
    
    @Column(name = "episode_type", nullable = false, length = 32)
    private String episodeType;
    
    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;
    
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private Map<String, Object> metadata;
    
    @Column(name = "created_time", nullable = false)
    private LocalDateTime createdTime;
    
    @Column(name = "last_access_time", nullable = false)
    private LocalDateTime lastAccessTime;
    
    @Column(name = "access_count", nullable = false)
    private Integer accessCount;
    
    @Column(name = "importance_score", nullable = false, precision = 5, scale = 4)
    private Double importanceScore;
    
    // 构造器
    public EpisodicMemoryEntity() {
        this.id = UUID.randomUUID().toString();
        this.createdTime = LocalDateTime.now();
        this.lastAccessTime = LocalDateTime.now();
        this.accessCount = 1;
        this.metadata = new HashMap<>();
        this.importanceScore = 0.0;
    }
    
    public EpisodicMemoryEntity(String userId, String conversationId, String episodeType, String content) {
        this();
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
    
    public Integer getAccessCount() { return accessCount; }
    public void setAccessCount(Integer accessCount) { this.accessCount = accessCount; }
    
    public Double getImportanceScore() { return importanceScore; }
    public void setImportanceScore(Double importanceScore) { this.importanceScore = importanceScore; }
    
    // 业务方法
    public void incrementAccessCount() {
        this.accessCount++;
        this.lastAccessTime = LocalDateTime.now();
    }
    
    public void updateImportanceScore(double score) {
        this.importanceScore = score;
    }
    
    @PrePersist
    protected void onCreate() {
        if (id == null) {
            id = UUID.randomUUID().toString();
        }
        if (createdTime == null) {
            createdTime = LocalDateTime.now();
        }
        if (lastAccessTime == null) {
            lastAccessTime = LocalDateTime.now();
        }
        if (accessCount == null) {
            accessCount = 1;
        }
        if (importanceScore == null) {
            importanceScore = 0.0;
        }
        if (metadata == null) {
            metadata = new HashMap<>();
        }
    }
    
    @PreUpdate
    protected void onUpdate() {
        lastAccessTime = LocalDateTime.now();
    }
}