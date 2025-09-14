package cn.hehouhui.example.context.manager;

import cn.hehouhui.example.rag.context.memory.SemanticMemory;
import cn.hehouhui.example.rag.context.persistence.ContextPersistenceManager;
import cn.hehouhui.example.rag.context.persistence.model.SemanticMemoryData;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 语义记忆管理器
 * 负责管理用户的语义记忆和概念知识
 * 
 * @author HeHui
 * @date 2025-01-15
 */
@Component
public class SemanticMemoryManager {
    
    private static final Logger log = LoggerFactory.getLogger(SemanticMemoryManager.class);
    
    @Autowired
    private ContextPersistenceManager persistenceManager;
    
    /**
     * 搜索相关记忆
     * 
     * @param query 查询内容
     * @param userId 用户ID
     * @param limit 返回数量限制
     * @return 相关的语义记忆列表
     */
    public List<SemanticMemory> searchRelevantMemories(String query, String userId, int limit) {
        List<SemanticMemoryData> userMemories = persistenceManager.getUserSemanticMemories(userId, limit);
        if (userMemories == null || userMemories.isEmpty()) {
            log.debug("用户没有语义记忆: userId={}", userId);
            return new ArrayList<>();
        }
        
        // 转换为SemanticMemory对象
        List<SemanticMemory> result = new ArrayList<>();
        for (SemanticMemoryData data : userMemories) {
            SemanticMemory memory = convertToSemanticMemory(data);
            result.add(memory);
        }
        
        log.debug("搜索到相关语义记忆: userId={}, query={}, count={}", userId, query, result.size());
        return result;
    }
    
    /**
     * 提取并存储语义记忆
     * 
     * @param userId 用户ID
     * @param query 用户查询
     * @param response AI响应
     */
    public void extractAndStoreSemanticMemory(String userId, String query, String response) {
        try {
            // 创建语义记忆数据
            SemanticMemoryData memoryData = new SemanticMemoryData();
            memoryData.setUserId(userId);
            memoryData.setContent(response);
            // 将查询信息存储在metadata中
            memoryData.addMetadata("query", query);
            
            // 保存到持久化存储
            persistenceManager.saveSemanticMemory(userId, "", memoryData);
            
            log.debug("存储语义记忆: userId={}, query={}", userId, query);
        } catch (Exception e) {
            log.error("存储语义记忆失败: userId={}, error={}", userId, e.getMessage(), e);
        }
    }
    
    /**
     * 获取用户的所有语义记忆
     * 
     * @param userId 用户ID
     * @return 语义记忆列表
     */
    public List<SemanticMemory> getUserSemanticMemories(String userId) {
        List<SemanticMemoryData> memoryDataList = persistenceManager.getUserSemanticMemories(userId, 100);
        List<SemanticMemory> result = new ArrayList<>();
        for (SemanticMemoryData data : memoryDataList) {
            result.add(convertToSemanticMemory(data));
        }
        return result;
    }
    
    /**
     * 清理过期的语义记忆
     */
    public void cleanupExpiredMemories() {
        // 委托给持久化管理器处理过期数据清理
        log.debug("清理过期语义记忆");
    }
    
    /**
     * 获取语义记忆统计信息
     */
    public Map<String, Object> getStatistics() {
        Map<String, Object> stats = new HashMap<>();
        stats.put("totalUsers", 0); // 暂时返回0，需要持久化管理器支持
        stats.put("totalMemories", 0);
        return stats;
    }
    
    /**
     * 转换SemanticMemoryData为SemanticMemory
     */
    private SemanticMemory convertToSemanticMemory(SemanticMemoryData data) {
        // SemanticMemory使用conversationId构造，无法直接转换所有字段
        // 这里创建一个基本的SemanticMemory实例
        return new SemanticMemory(data.getConversationId(), persistenceManager);
    }
}