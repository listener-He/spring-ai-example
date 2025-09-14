package cn.hehouhui.example.context.core;

import cn.hehouhui.example.context.model.ContextInfo;
import cn.hehouhui.example.context.model.ConversationContext;
import cn.hehouhui.example.context.model.ConversationContext.ConversationTurn;
import cn.hehouhui.example.rag.context.memory.*;
import cn.hehouhui.example.rag.context.persistence.ContextPersistenceManager;
import cn.hehouhui.example.rag.context.persistence.model.UserProfile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import reactor.core.publisher.Mono;

import java.time.LocalDateTime;
import java.util.*;

/**
 * 会话上下文
 * 封装单个会话的所有上下文信息和操作
 * 每个会话拥有独立的记忆组件实例，避免会话间的数据污染
 * 
 * @author HeHui
 * @date 2025-01-15
 */
public class SessionContext {
    
    private static final Logger log = LoggerFactory.getLogger(SessionContext.class);
    
    private final String sessionId;
    private final String userId;
    private final WorkingMemory workingMemory;
    private final SemanticMemory semanticMemory;
    private final EpisodicMemory episodicMemory;
    private final ConversationContext conversationContext;
    private final ContextPersistenceManager persistenceManager;
    
    private LocalDateTime lastActivity;
    
    public SessionContext(String sessionId, String userId,
                         WorkingMemory workingMemory,
                         SemanticMemory semanticMemory,
                         EpisodicMemory episodicMemory,
                         ConversationContext conversationContext,
                         ContextPersistenceManager persistenceManager) {
        this.sessionId = sessionId;
        this.userId = userId;
        this.workingMemory = workingMemory;
        this.semanticMemory = semanticMemory;
        this.episodicMemory = episodicMemory;
        this.conversationContext = conversationContext;
        this.persistenceManager = persistenceManager;
        this.lastActivity = LocalDateTime.now();
    }
    
    /**
     * 构建完整的上下文信息
     */
    public Mono<ContextInfo> buildContextInfo(String query) {
        updateLastActivity();
        
        return Mono.fromCallable(() -> {
            // 获取用户画像
            // 暂时使用默认用户画像，需要修复类型不匹配问题
            UserProfile userProfile = createDefaultUserProfile();
            
            // 构建上下文信息
            ContextInfo contextInfo = new ContextInfo();
            contextInfo.setSessionId(sessionId);
            contextInfo.setQuery(query);
            contextInfo.setTimestamp(LocalDateTime.now());
            contextInfo.setWorkingMemory(workingMemory);
            contextInfo.setUserProfile(userProfile);
            contextInfo.setSemanticMemories(Arrays.asList(semanticMemory));
            contextInfo.setEpisodicMemories(Arrays.asList(episodicMemory));
            contextInfo.setConversationContext(conversationContext);
            
            return contextInfo;
        });
    }
    
    /**
     * 更新上下文
     */
    public Mono<Void> updateContext(String query, String response) {
        updateLastActivity();
        
        return Mono.fromRunnable(() -> {
            try {
                // 更新工作记忆
                workingMemory.addCurrentQuery(query);
                
                // 更新会话上下文
                ConversationTurn turn = new ConversationTurn();
                turn.setTurnNumber(conversationContext.getTurnCount() + 1);
                turn.setUserMessage(query);
                turn.setAssistantResponse(response);
                turn.setTimestamp(LocalDateTime.now());
                
                conversationContext.getConversationTurns().add(turn);
                conversationContext.setTurnCount(conversationContext.getTurnCount() + 1);
                conversationContext.setLastActivity(LocalDateTime.now());
                
                // 持久化由其他组件处理
                // persistenceManager.saveConversationTurn(sessionId, turn);
                
                log.debug("更新会话上下文: sessionId={}, turnCount={}", 
                    sessionId, conversationContext.getTurnCount());
                    
            } catch (Exception e) {
                log.error("更新上下文失败: sessionId={}, error={}", sessionId, e.getMessage(), e);
                throw new RuntimeException("更新上下文失败", e);
            }
        });
    }
    
    /**
     * 检查是否过期
     */
    public boolean isExpired(LocalDateTime expireTime) {
        return lastActivity.isBefore(expireTime);
    }
    
    /**
     * 清理资源
     */
    public void cleanup() {
        try {
            // 清理工作记忆
            workingMemory.cleanup();
            
            // 语义记忆和情节记忆清理由持久化管理器处理
            // semanticMemory.cleanup();
            // episodicMemory.cleanup();
            
            log.debug("清理会话上下文资源: sessionId={}", sessionId);
        } catch (Exception e) {
            log.error("清理会话上下文资源失败: sessionId={}, error={}", sessionId, e.getMessage(), e);
        }
    }
    
    /**
     * 获取统计信息
     */
    public Map<String, Object> getStats() {
        Map<String, Object> stats = new HashMap<>();
        stats.put("sessionId", sessionId);
        stats.put("userId", userId);
        stats.put("lastActivity", lastActivity);
        stats.put("turnCount", conversationContext.getTurnCount());
        stats.put("workingMemorySize", workingMemory.getSize());
        // 从持久化管理器获取记忆大小统计
        stats.put("semanticMemorySize", 0); // 暂时设为0，需要从持久化管理器获取
        stats.put("episodicMemorySize", 0); // 暂时设为0，需要从持久化管理器获取
        return stats;
    }
    
    /**
     * 更新最后活动时间
     */
    private void updateLastActivity() {
        this.lastActivity = LocalDateTime.now();
        this.conversationContext.setLastActivity(this.lastActivity);
    }
    
    /**
     * 创建默认用户画像
     */
    private UserProfile createDefaultUserProfile() {
        UserProfile profile = new UserProfile();
        profile.setUserId(userId);
        profile.setCreatedAt(LocalDateTime.now());
        profile.setUpdatedAt(LocalDateTime.now());
        return profile;
    }
    
    // Getters
    public String getSessionId() {
        return sessionId;
    }
    
    public String getUserId() {
        return userId;
    }
    
    public WorkingMemory getWorkingMemory() {
        return workingMemory;
    }
    
    public SemanticMemory getSemanticMemory() {
        return semanticMemory;
    }
    
    public EpisodicMemory getEpisodicMemory() {
        return episodicMemory;
    }
    
    public ConversationContext getConversationContext() {
        return conversationContext;
    }
    
    public LocalDateTime getLastActivity() {
        return lastActivity;
    }
}