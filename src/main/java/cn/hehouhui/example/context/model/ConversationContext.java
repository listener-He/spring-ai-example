package cn.hehouhui.example.context.model;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 会话上下文
 * 管理单个会话的状态和历史
 * 
 * @author HeHui
 * @date 2025-01-15
 */
@Data
public class ConversationContext {
    
    /**
     * 会话ID
     */
    private String sessionId;
    
    /**
     * 用户ID
     */
    private String userId;
    
    /**
     * 会话开始时间
     */
    private LocalDateTime startTime;
    
    /**
     * 最后活动时间
     */
    private LocalDateTime lastActivity;
    
    /**
     * 对话轮次数
     */
    private int turnCount;
    
    /**
     * 对话轮次列表
     */
    private List<ConversationTurn> conversationTurns;
    
    /**
     * 会话状态
     */
    private ConversationStatus status = ConversationStatus.ACTIVE;
    
    /**
     * 会话主题
     */
    private String topic;
    
    /**
     * 会话标签
     */
    private List<String> tags;
    
    public ConversationContext() {
        this.conversationTurns = new ArrayList<>();
        this.tags = new ArrayList<>();
        this.startTime = LocalDateTime.now();
        this.lastActivity = LocalDateTime.now();
    }
    
    // Getters and Setters
    public String getSessionId() { return sessionId; }
    public void setSessionId(String sessionId) { this.sessionId = sessionId; }
    
    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
    
    public LocalDateTime getStartTime() { return startTime; }
    public void setStartTime(LocalDateTime startTime) { this.startTime = startTime; }
    
    public LocalDateTime getLastActivity() { return lastActivity; }
    public void setLastActivity(LocalDateTime lastActivity) { this.lastActivity = lastActivity; }
    
    public int getTurnCount() { return turnCount; }
    public void setTurnCount(int turnCount) { this.turnCount = turnCount; }
    
    public List<ConversationTurn> getConversationTurns() { return conversationTurns; }
    public void setConversationTurns(List<ConversationTurn> conversationTurns) { this.conversationTurns = conversationTurns; }
    
    public ConversationStatus getStatus() { return status; }
    public void setStatus(ConversationStatus status) { this.status = status; }
    
    public String getTopic() { return topic; }
    public void setTopic(String topic) { this.topic = topic; }
    
    public List<String> getTags() { return tags; }
    public void setTags(List<String> tags) { this.tags = tags; }
    
    /**
     * 添加对话轮次
     */
    public void addTurn(String userMessage, String assistantResponse) {
        ConversationTurn turn = new ConversationTurn();
        turn.setTurnNumber(turnCount + 1);
        turn.setUserMessage(userMessage);
        turn.setAssistantResponse(assistantResponse);
        turn.setTimestamp(LocalDateTime.now());
        
        conversationTurns.add(turn);
        turnCount++;
        updateLastActivity();
    }
    
    /**
     * 更新最后活动时间
     */
    public void updateLastActivity() {
        this.lastActivity = LocalDateTime.now();
    }
    
    /**
     * 获取最近的对话轮次
     */
    public List<ConversationTurn> getRecentTurns(int count) {
        int size = conversationTurns.size();
        int fromIndex = Math.max(0, size - count);
        return conversationTurns.subList(fromIndex, size);
    }
    
    /**
     * 获取会话持续时间（分钟）
     */
    public long getDurationMinutes() {
        return java.time.Duration.between(startTime, lastActivity).toMinutes();
    }
    
    /**
     * 检查会话是否过期
     */
    public boolean isExpired(int expireHours) {
        return lastActivity.isBefore(LocalDateTime.now().minusHours(expireHours));
    }
    
    /**
     * 对话轮次
     */
    public static class ConversationTurn {
        private int turnNumber;
        private String userMessage;
        private String assistantResponse;
        private LocalDateTime timestamp;
        private String sentiment;
        private List<String> extractedEntities;

        public ConversationTurn() {
            this.extractedEntities = new ArrayList<>();
        }
        
        // Getters and Setters
        public int getTurnNumber() { return turnNumber; }
        public void setTurnNumber(int turnNumber) { this.turnNumber = turnNumber; }
        
        public String getUserMessage() { return userMessage; }
        public void setUserMessage(String userMessage) { this.userMessage = userMessage; }
        
        public String getAssistantResponse() { return assistantResponse; }
        public void setAssistantResponse(String assistantResponse) { this.assistantResponse = assistantResponse; }
        
        public LocalDateTime getTimestamp() { return timestamp; }
        public void setTimestamp(LocalDateTime timestamp) { this.timestamp = timestamp; }
        
        public String getSentiment() { return sentiment; }
        public void setSentiment(String sentiment) { this.sentiment = sentiment; }
        
        public List<String> getExtractedEntities() { return extractedEntities; }
        public void setExtractedEntities(List<String> extractedEntities) { this.extractedEntities = extractedEntities; }
    }
    
    /**
     * 会话状态枚举
     */
    public enum ConversationStatus {
        ACTIVE,     // 活跃
        PAUSED,     // 暂停
        COMPLETED,  // 完成
        EXPIRED     // 过期
    }
}