package cn.hehouhui.example.rag.context.persistence.model;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 用户画像数据模型
 * 用于MongoDB存储的用户画像信息
 * 
 * @author HeHui
 * @date 2025-01-15
 */
public class UserProfileData {
    
    private String id;
    private String userId;
    private String conversationId;
    private String domain; // 用户领域
    private String industry; // 用户行业
    private String useCase; // 使用场景
    private String experienceLevel; // 经验水平
    private String preferences; // 用户偏好（JSON格式）
    private List<String> frequentEntities; // 高频实体
    private List<String> tags; // 用户标签
    private double confidenceScore; // 画像置信度
    private LocalDateTime createdTime;
    private LocalDateTime lastAccessTime;
    private int accessCount;
    
    public UserProfileData() {
        this.frequentEntities = new ArrayList<>();
        this.tags = new ArrayList<>();
        this.createdTime = LocalDateTime.now();
        this.lastAccessTime = LocalDateTime.now();
        this.accessCount = 0;
        this.confidenceScore = 0.0;
    }
    
    public UserProfileData(String id, String userId, String conversationId, String domain) {
        this();
        this.id = id;
        this.userId = userId;
        this.conversationId = conversationId;
        this.domain = domain;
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
    
    public String getDomain() {
        return domain;
    }
    
    public void setDomain(String domain) {
        this.domain = domain;
    }
    
    public String getIndustry() {
        return industry;
    }
    
    public void setIndustry(String industry) {
        this.industry = industry;
    }
    
    public String getUseCase() {
        return useCase;
    }
    
    public void setUseCase(String useCase) {
        this.useCase = useCase;
    }
    
    public String getExperienceLevel() {
        return experienceLevel;
    }
    
    public void setExperienceLevel(String experienceLevel) {
        this.experienceLevel = experienceLevel;
    }
    
    public String getPreferences() {
        return preferences;
    }
    
    public void setPreferences(String preferences) {
        this.preferences = preferences;
    }
    
    public List<String> getFrequentEntities() {
        return frequentEntities;
    }
    
    public void setFrequentEntities(List<String> frequentEntities) {
        this.frequentEntities = frequentEntities;
    }
    
    public List<String> getTags() {
        return tags;
    }
    
    public void setTags(List<String> tags) {
        this.tags = tags;
    }
    
    public double getConfidenceScore() {
        return confidenceScore;
    }
    
    public void setConfidenceScore(double confidenceScore) {
        this.confidenceScore = confidenceScore;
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
    
    // 业务方法
    
    /**
     * 增加访问计数
     */
    public void incrementAccessCount() {
        this.accessCount++;
        this.lastAccessTime = LocalDateTime.now();
    }
    
    /**
     * 更新置信度分数
     */
    public void updateConfidenceScore(double score) {
        this.confidenceScore = score;
        this.lastAccessTime = LocalDateTime.now();
    }
    
    /**
     * 添加标签
     */
    public void addTag(String tag) {
        if (tag != null && !tag.trim().isEmpty() && !this.tags.contains(tag)) {
            this.tags.add(tag);
        }
    }
    
    /**
     * 移除标签
     */
    public void removeTag(String tag) {
        this.tags.remove(tag);
    }
    
    /**
     * 添加高频实体
     */
    public void addFrequentEntity(String entity) {
        if (entity != null && !entity.trim().isEmpty() && !this.frequentEntities.contains(entity)) {
            this.frequentEntities.add(entity);
        }
    }
    
    /**
     * 移除高频实体
     */
    public void removeFrequentEntity(String entity) {
        this.frequentEntities.remove(entity);
    }
    
    /**
     * 检查是否有偏好设置
     */
    public boolean hasPreferences() {
        return preferences != null && !preferences.trim().isEmpty() && !preferences.equals("{}");
    }
    
    /**
     * 检查是否有标签
     */
    public boolean hasTags() {
        return tags != null && !tags.isEmpty();
    }
    
    /**
     * 检查是否有高频实体
     */
    public boolean hasFrequentEntities() {
        return frequentEntities != null && !frequentEntities.isEmpty();
    }
    
    /**
     * 获取画像完整度（0-1）
     */
    public double getCompletenessScore() {
        double score = 0.0;
        int totalFields = 8;
        
        if (domain != null && !domain.trim().isEmpty()) score += 1.0;
        if (industry != null && !industry.trim().isEmpty()) score += 1.0;
        if (useCase != null && !useCase.trim().isEmpty()) score += 1.0;
        if (experienceLevel != null && !experienceLevel.trim().isEmpty()) score += 1.0;
        if (hasPreferences()) score += 1.0;
        if (hasFrequentEntities()) score += 1.0;
        if (hasTags()) score += 1.0;
        if (confidenceScore > 0.0) score += 1.0;
        
        return score / totalFields;
    }
    
    /**
     * 检查画像是否有效
     */
    public boolean isValid() {
        return id != null && !id.trim().isEmpty() &&
               userId != null && !userId.trim().isEmpty() &&
               (domain != null && !domain.trim().isEmpty() ||
                industry != null && !industry.trim().isEmpty() ||
                hasPreferences() || hasTags());
    }
    
    /**
     * 合并另一个用户画像数据
     */
    public void merge(UserProfileData other) {
        if (other == null) return;
        
        // 更新基本信息（如果当前为空）
        if (this.domain == null && other.domain != null) {
            this.domain = other.domain;
        }
        if (this.industry == null && other.industry != null) {
            this.industry = other.industry;
        }
        if (this.useCase == null && other.useCase != null) {
            this.useCase = other.useCase;
        }
        if (this.experienceLevel == null && other.experienceLevel != null) {
            this.experienceLevel = other.experienceLevel;
        }
        if (!this.hasPreferences() && other.hasPreferences()) {
            this.preferences = other.preferences;
        }
        
        // 合并标签和实体
        if (other.hasTags()) {
            for (String tag : other.tags) {
                this.addTag(tag);
            }
        }
        if (other.hasFrequentEntities()) {
            for (String entity : other.frequentEntities) {
                this.addFrequentEntity(entity);
            }
        }
        
        // 更新置信度（取较高值）
        if (other.confidenceScore > this.confidenceScore) {
            this.confidenceScore = other.confidenceScore;
        }
        
        // 累加访问次数
        this.accessCount += other.accessCount;
        
        // 更新时间
        this.lastAccessTime = LocalDateTime.now();
    }
    
    @Override
    public String toString() {
        return "UserProfileData{" +
                "id='" + id + '\'' +
                ", userId='" + userId + '\'' +
                ", domain='" + domain + '\'' +
                ", industry='" + industry + '\'' +
                ", useCase='" + useCase + '\'' +
                ", experienceLevel='" + experienceLevel + '\'' +
                ", tagsCount=" + (tags != null ? tags.size() : 0) +
                ", entitiesCount=" + (frequentEntities != null ? frequentEntities.size() : 0) +
                ", confidenceScore=" + confidenceScore +
                ", accessCount=" + accessCount +
                ", createdTime=" + createdTime +
                '}';
    }
    
    @Override
    public boolean equals(Object obj) {
        if (this == obj) return true;
        if (obj == null || getClass() != obj.getClass()) return false;
        
        UserProfileData that = (UserProfileData) obj;
        return id != null ? id.equals(that.id) : that.id == null;
    }
    
    @Override
    public int hashCode() {
        return id != null ? id.hashCode() : 0;
    }
}