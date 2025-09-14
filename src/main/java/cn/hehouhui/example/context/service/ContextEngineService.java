package cn.hehouhui.example.context.service;

import cn.hehouhui.example.context.model.*;
import cn.hehouhui.example.context.manager.*;
import cn.hehouhui.example.rag.context.persistence.model.UserProfile;
import cn.hehouhui.example.rag.context.persistence.ContextPersistenceManager;
import cn.hehouhui.example.rag.context.persistence.model.EpisodicMemoryData;
import cn.hehouhui.example.rag.context.memory.*;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

import java.time.LocalDateTime;
import java.util.*;

/**
 * 上下文引擎服务
 * 负责管理和协调不同类型的上下文信息
 * 
 * @author HeHui
 * @date 2025-01-15
 */
@Service
@RequiredArgsConstructor
public class ContextEngineService {

    private static final Logger log = LoggerFactory.getLogger(ContextEngineService.class);

    private final WorkingMemoryManager workingMemoryManager;
    private final SemanticMemoryManager semanticMemoryManager;
    private final ContextPersistenceManager persistenceManager;
    private final UserProfileManager userProfileManager;
    
    
    /**
     * 获取工作记忆实例
     * @param sessionId 会话ID
     * @param maxSize 最大容量
     * @return 工作记忆实例
     */
    public WorkingMemory getWorkingMemory(String sessionId, int maxSize) {
        // 直接从持久化管理器获取或创建
        return workingMemoryManager.getWorkingMemory(sessionId);
    }
    
    /**
     * 获取语义记忆实例
     * @param sessionId 会话ID
     * @param maxSize 最大容量
     * @return 语义记忆实例
     */
    public SemanticMemory getSemanticMemory(String sessionId, int maxSize) {
        // 通过持久化管理器获取
        return semanticMemoryManager.getSemanticMemory(sessionId);
    }
    
    /**
     * 获取情景记忆实例
     * @param sessionId 会话ID
     * @param maxSize 最大容量
     * @return 情景记忆实例
     */
    public EpisodicMemory getEpisodicMemory(String sessionId, int maxSize) {
        // 通过持久化管理器获取
        return persistenceManager.getEpisodicMemory(sessionId, maxSize);
    }
    
    /**
     * 获取完整的上下文信息
     * 
     * @param sessionId 会话ID
     * @param userId 用户ID（可选）
     * @param query 查询内容
     * @return 上下文信息
     */
    public Mono<ContextInfo> getContextInfo(String sessionId, String userId, String query) {
        return Mono.fromCallable(() -> {
            ContextInfo.ContextInfoBuilder builder = ContextInfo.builder()
                .sessionId(sessionId)
                .query(query)
                .timestamp(LocalDateTime.now());
            
            // 获取工作记忆（会话级短期记忆）
            WorkingMemory workingMemory = workingMemoryManager.getWorkingMemory(sessionId);
            builder.workingMemory(workingMemory);
            
            // 如果有用户ID，获取用户相关上下文
            if (userId != null && !userId.trim().isEmpty()) {
                // 获取用户画像
                UserProfile userProfile = userProfileManager.getUserProfile(userId);
                builder.userProfile(userProfile);
                
                // 获取用户的情节记忆
                List<EpisodicMemoryData> episodicMemories = persistenceManager.getUserEpisodicMemories(userId, LocalDateTime.now().minusDays(30), LocalDateTime.now(), 10);
                // 转换为EpisodicMemory对象
                List<EpisodicMemory> memoryList = new ArrayList<>();
                // 暂时使用空列表，因为需要重构数据转换逻辑
                builder.episodicMemories(memoryList);
                
                // 获取语义记忆（基于查询的相关记忆）
                List<SemanticMemory> semanticMemories = semanticMemoryManager.searchRelevantMemories(query, userId, 5);
                builder.semanticMemories(semanticMemories);
            }
            
            return builder.build();
        })
        .doOnNext(contextInfo -> {
            log.debug("获取上下文信息完成: sessionId={}, userId={}, 工作记忆项数={}, 语义记忆项数={}, 情节记忆项数={}",
                sessionId, userId,
                contextInfo.getWorkingMemory() != null ? contextInfo.getWorkingMemory().getSize() : 0,
                contextInfo.getSemanticMemories() != null ? contextInfo.getSemanticMemories().size() : 0,
                contextInfo.getEpisodicMemories() != null ? contextInfo.getEpisodicMemories().size() : 0);
        })
        .onErrorResume(throwable -> {
            log.error("获取上下文信息失败: sessionId={}, userId={}, error={}", sessionId, userId, throwable.getMessage(), throwable);
            return Mono.error(new RuntimeException("获取上下文信息失败", throwable));
        });
    }
    
    /**
     * 更新上下文信息
     * 
     * @param sessionId 会话ID
     * @param userId 用户ID
     * @param query 用户查询
     * @param response 系统响应
     * @return 空的Mono表示操作完成
     */
    public Mono<Void> updateContext(String sessionId, String userId, String query, String response) {
        return Mono.fromRunnable(() -> {
            try {
                // 更新工作记忆
                workingMemoryManager.addInteraction(sessionId, query, response);
                
                // 如果有用户ID，更新用户相关上下文
                if (userId != null && !userId.trim().isEmpty()) {
                    // 更新用户画像
                    userProfileManager.updateUserInteraction(userId, query, response);
                    
                    // 添加情节记忆
                    // 创建情节记忆数据并保存
                    EpisodicMemoryData episodicData = new EpisodicMemoryData();
                    episodicData.setUserId(userId);
                    episodicData.setConversationId(sessionId);
                    episodicData.setEpisodeType("conversation_turn");
                    episodicData.setContent("Query: " + query + "\nResponse: " + response);
                    persistenceManager.saveEpisodicMemory(userId, sessionId, episodicData);
                    
                    // 提取并存储语义记忆
                    semanticMemoryManager.extractAndStoreSemanticMemory(userId, query, response);
                }
                
                log.debug("上下文更新完成: sessionId={}, userId={}", sessionId, userId);
            } catch (Exception e) {
                log.error("更新上下文失败: sessionId={}, userId={}, error={}", sessionId, userId, e.getMessage(), e);
                throw new RuntimeException("更新上下文失败", e);
            }
        });
    }
    
    /**
     * 清理过期的会话上下文
     */
    public void cleanupExpiredContexts() {
        // 由于现在完全依赖持久化存储，此处可以清理一些临时数据或执行其他维护任务
        log.debug("执行上下文清理任务");
    }
}
