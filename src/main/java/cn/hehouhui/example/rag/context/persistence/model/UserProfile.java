package cn.hehouhui.example.rag.context.persistence.model;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

/**
 * 用户画像模型
 * 用于内存中管理用户画像信息
 * 
 * @author HeHui
 * @date 2025-01-15
 */
public class UserProfile {
    
    private String userId;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private LocalDateTime lastInteractionAt;
    private int interactionCount;
    private Map<String, Object> preferences;
    private Map<String, Object> interests;
    private Map<String, Object> behaviorPatterns;
    
    // 用户基本信息
    private String domain;
    private String industry;
    private String useCase;
    private String experienceLevel;
    private String preferredLanguage;
    
    public UserProfile() {
        this.preferences = new HashMap<>();
        this.interests = new HashMap<>();
        this.behaviorPatterns = new HashMap<>();
        this.interactionCount = 0;
    }
    
    // Getters and Setters
    
    public String getUserId() {
        return userId;
    }
    
    public void setUserId(String userId) {
        this.userId = userId;
    }
    
    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
    
    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
    
    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }
    
    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
    
    public LocalDateTime getLastInteractionAt() {
        return lastInteractionAt;
    }
    
    public void setLastInteractionAt(LocalDateTime lastInteractionAt) {
        this.lastInteractionAt = lastInteractionAt;
    }
    
    public int getInteractionCount() {
        return interactionCount;
    }
    
    public void setInteractionCount(int interactionCount) {
        this.interactionCount = interactionCount;
    }
    
    public Map<String, Object> getPreferences() {
        return preferences;
    }
    
    public void setPreferences(Map<String, Object> preferences) {
        this.preferences = preferences;
    }
    
    public Map<String, Object> getInterests() {
        return interests;
    }
    
    public void setInterests(Map<String, Object> interests) {
        this.interests = interests;
    }
    
    public Map<String, Object> getBehaviorPatterns() {
        return behaviorPatterns;
    }
    
    public void setBehaviorPatterns(Map<String, Object> behaviorPatterns) {
        this.behaviorPatterns = behaviorPatterns;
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
    
    public String getPreferredLanguage() {
        return preferredLanguage;
    }
    
    public void setPreferredLanguage(String preferredLanguage) {
        this.preferredLanguage = preferredLanguage;
    }
    
    @Override
    public String toString() {
        return "UserProfile{" +
                "userId='" + userId + '\'' +
                ", interactionCount=" + interactionCount +
                ", domain='" + domain + '\'' +
                ", industry='" + industry + '\'' +
                ", createdAt=" + createdAt +
                '}';
    }
}