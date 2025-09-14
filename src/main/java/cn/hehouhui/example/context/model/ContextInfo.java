package cn.hehouhui.example.context.model;

import cn.hehouhui.example.rag.context.memory.*;
import cn.hehouhui.example.rag.context.persistence.model.UserProfile;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 上下文信息聚合类
 * 包含所有类型的上下文数据
 * 
 * @author HeHui
 * @date 2025-01-15
 */
public class ContextInfo {
    
    private String sessionId;
    private String query;
    private LocalDateTime timestamp;
    private WorkingMemory workingMemory;
    private UserProfile userProfile;
    private List<SemanticMemory> semanticMemories;
    private List<EpisodicMemory> episodicMemories;
    private ConversationContext conversationContext;
    
    public ContextInfo() {}
    
    public ContextInfo(String sessionId, String query, LocalDateTime timestamp, WorkingMemory workingMemory, 
                      UserProfile userProfile, List<SemanticMemory> semanticMemories, 
                      List<EpisodicMemory> episodicMemories, ConversationContext conversationContext) {
        this.sessionId = sessionId;
        this.query = query;
        this.timestamp = timestamp;
        this.workingMemory = workingMemory;
        this.userProfile = userProfile;
        this.semanticMemories = semanticMemories;
        this.episodicMemories = episodicMemories;
        this.conversationContext = conversationContext;
    }
    
    // Getters and Setters
    public String getSessionId() { return sessionId; }
    public void setSessionId(String sessionId) { this.sessionId = sessionId; }
    
    public String getQuery() { return query; }
    public void setQuery(String query) { this.query = query; }
    
    public LocalDateTime getTimestamp() { return timestamp; }
    public void setTimestamp(LocalDateTime timestamp) { this.timestamp = timestamp; }
    
    public WorkingMemory getWorkingMemory() { return workingMemory; }
    public void setWorkingMemory(WorkingMemory workingMemory) { this.workingMemory = workingMemory; }
    
    public UserProfile getUserProfile() { return userProfile; }
    public void setUserProfile(UserProfile userProfile) { this.userProfile = userProfile; }
    
    public List<SemanticMemory> getSemanticMemories() { return semanticMemories; }
    public void setSemanticMemories(List<SemanticMemory> semanticMemories) { this.semanticMemories = semanticMemories; }
    
    public List<EpisodicMemory> getEpisodicMemories() { return episodicMemories; }
    public void setEpisodicMemories(List<EpisodicMemory> episodicMemories) { this.episodicMemories = episodicMemories; }
    
    public ConversationContext getConversationContext() { return conversationContext; }
    public void setConversationContext(ConversationContext conversationContext) { this.conversationContext = conversationContext; }
    
    // Builder pattern
    public static ContextInfoBuilder builder() {
        return new ContextInfoBuilder();
    }
    
    public static class ContextInfoBuilder {
        private String sessionId;
        private String query;
        private LocalDateTime timestamp;
        private WorkingMemory workingMemory;
        private UserProfile userProfile;
        private List<SemanticMemory> semanticMemories;
        private List<EpisodicMemory> episodicMemories;
        private ConversationContext conversationContext;
        
        public ContextInfoBuilder sessionId(String sessionId) {
            this.sessionId = sessionId;
            return this;
        }
        
        public ContextInfoBuilder query(String query) {
            this.query = query;
            return this;
        }
        
        public ContextInfoBuilder timestamp(LocalDateTime timestamp) {
            this.timestamp = timestamp;
            return this;
        }
        
        public ContextInfoBuilder workingMemory(WorkingMemory workingMemory) {
            this.workingMemory = workingMemory;
            return this;
        }
        
        public ContextInfoBuilder userProfile(UserProfile userProfile) {
            this.userProfile = userProfile;
            return this;
        }
        
        public ContextInfoBuilder semanticMemories(List<SemanticMemory> semanticMemories) {
            this.semanticMemories = semanticMemories;
            return this;
        }
        
        public ContextInfoBuilder episodicMemories(List<EpisodicMemory> episodicMemories) {
            this.episodicMemories = episodicMemories;
            return this;
        }
        
        public ContextInfoBuilder conversationContext(ConversationContext conversationContext) {
            this.conversationContext = conversationContext;
            return this;
        }
        
        public ContextInfo build() {
            return new ContextInfo(sessionId, query, timestamp, workingMemory, userProfile, 
                                 semanticMemories, episodicMemories, conversationContext);
        }
    }
    
    /**
     * 获取上下文摘要
     */
    public String getContextSummary() {
        StringBuilder summary = new StringBuilder();
        
        if (userProfile != null) {
            summary.append("用户偏好: ").append(userProfile.getPreferences()).append("; ");
        }
        
        if (workingMemory != null && !workingMemory.isEmpty()) {
            summary.append("近期对话: ").append(workingMemory.getSummary()).append("; ");
        }
        
        if (semanticMemories != null && !semanticMemories.isEmpty()) {
            summary.append("相关知识: ");
            semanticMemories.stream()
                .limit(3)
                .forEach(memory -> summary.append(memory.getSummary()).append("; "));
        }
        
        return summary.toString();
    }
    
    /**
     * 检查是否有用户上下文
     */
    public boolean hasUserContext() {
        return userProfile != null;
    }
    
    /**
     * 检查是否有历史对话
     */
    public boolean hasConversationHistory() {
        return workingMemory != null && !workingMemory.isEmpty();
    }
}