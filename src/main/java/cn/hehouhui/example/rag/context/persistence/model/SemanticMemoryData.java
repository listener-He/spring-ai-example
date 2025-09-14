package cn.hehouhui.example.rag.context.persistence.model;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

/**
 * 语义记忆数据模型
 * 用于向量数据库存储的语义信息
 * 
 * @author HeHui
 * @date 2025-01-15
 */
public class SemanticMemoryData {
    
    private String id;
    private String userId;
    private String conversationId;
    private String content;
    private float[] embedding;
    private String semanticType; // concept, entity, relation, topic
    private Map<String, Object> metadata;
    private LocalDateTime createdTime;
    private LocalDateTime lastAccessTime;
    private int accessCount;
    private double relevanceScore;
    
    public SemanticMemoryData() {
        this.metadata = new HashMap<>();
        this.createdTime = LocalDateTime.now();
        this.lastAccessTime = LocalDateTime.now();
        this.accessCount = 0;
        this.relevanceScore = 0.0;
    }
    
    public SemanticMemoryData(String id, String userId, String conversationId, 
                            String content, float[] embedding, String semanticType) {
        this();
        this.id = id;
        this.userId = userId;
        this.conversationId = conversationId;
        this.content = content;
        this.embedding = embedding;
        this.semanticType = semanticType;
    }
    
    // Getters and Setters
    
    public String getId() {
        return id;
    }
    
    public void setId(String id) {
        this.id = id;
    }
    
    public String getUserId() {
        return userId;
    }
    
    public void setUserId(String userId) {
        this.userId = userId;
    }
    
    public String getConversationId() {
        return conversationId;
    }
    
    public void setConversationId(String conversationId) {
        this.conversationId = conversationId;
    }
    
    public String getContent() {
        return content;
    }
    
    public void setContent(String content) {
        this.content = content;
    }
    
    public float[] getEmbedding() {
        return embedding;
    }
    
    public void setEmbedding(float[] embedding) {
        this.embedding = embedding;
    }
    
    public String getSemanticType() {
        return semanticType;
    }
    
    public void setSemanticType(String semanticType) {
        this.semanticType = semanticType;
    }
    
    public Map<String, Object> getMetadata() {
        return metadata;
    }
    
    public void setMetadata(Map<String, Object> metadata) {
        this.metadata = metadata;
    }
    
    public LocalDateTime getCreatedTime() {
        return createdTime;
    }
    
    public void setCreatedTime(LocalDateTime createdTime) {
        this.createdTime = createdTime;
    }
    
    public LocalDateTime getLastAccessTime() {
        return lastAccessTime;
    }
    
    public void setLastAccessTime(LocalDateTime lastAccessTime) {
        this.lastAccessTime = lastAccessTime;
    }
    
    public int getAccessCount() {
        return accessCount;
    }
    
    public void setAccessCount(int accessCount) {
        this.accessCount = accessCount;
    }
    
    public double getRelevanceScore() {
        return relevanceScore;
    }
    
    public void setRelevanceScore(double relevanceScore) {
        this.relevanceScore = relevanceScore;
    }
    
    // 业务方法
    
    /**
     * 增加访问计数
     */
    public void incrementAccessCount() {
        this.accessCount++;
        this.lastAccessTime = LocalDateTime.now();
    }
    
    /**
     * 更新相关性分数
     */
    public void updateRelevanceScore(double score) {
        this.relevanceScore = score;
        this.lastAccessTime = LocalDateTime.now();
    }
    
    /**
     * 添加元数据
     */
    public void addMetadata(String key, Object value) {
        this.metadata.put(key, value);
    }
    
    /**
     * 获取元数据
     */
    public Object getMetadata(String key) {
        return this.metadata.get(key);
    }
    
    /**
     * 检查是否包含特定元数据
     */
    public boolean hasMetadata(String key) {
        return this.metadata.containsKey(key);
    }
    
    /**
     * 计算向量维度
     */
    public int getEmbeddingDimension() {
        return embedding != null ? embedding.length : 0;
    }
    
    /**
     * 检查数据是否有效
     */
    public boolean isValid() {
        return id != null && !id.trim().isEmpty() &&
               userId != null && !userId.trim().isEmpty() &&
               content != null && !content.trim().isEmpty() &&
               embedding != null && embedding.length > 0;
    }
    
    @Override
    public String toString() {
        return "SemanticMemoryData{" +
                "id='" + id + '\'' +
                ", userId='" + userId + '\'' +
                ", conversationId='" + conversationId + '\'' +
                ", semanticType='" + semanticType + '\'' +
                ", accessCount=" + accessCount +
                ", relevanceScore=" + relevanceScore +
                ", createdTime=" + createdTime +
                '}';
    }
    
    @Override
    public boolean equals(Object obj) {
        if (this == obj) return true;
        if (obj == null || getClass() != obj.getClass()) return false;
        
        SemanticMemoryData that = (SemanticMemoryData) obj;
        return id != null ? id.equals(that.id) : that.id == null;
    }
    
    @Override
    public int hashCode() {
        return id != null ? id.hashCode() : 0;
    }
}