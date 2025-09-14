package cn.hehouhui.example.context.manager;

import cn.hehouhui.example.rag.context.memory.WorkingMemory;
import cn.hehouhui.example.rag.context.persistence.ContextPersistenceManager;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 工作记忆管理器
 * 负责管理会话级的短期记忆
 * 
 * @author HeHui
 * @date 2025-01-15
 */
@Component
public class WorkingMemoryManager {
    
    private static final Logger log = LoggerFactory.getLogger(WorkingMemoryManager.class);
    
    @Autowired
    private ContextPersistenceManager persistenceManager;
    
    /**
     * 获取工作记忆
     * 
     * @param sessionId 会话ID
     * @return 工作记忆
     */
    public WorkingMemory getWorkingMemory(String sessionId) {
        log.debug("创建工作记忆: sessionId={}", sessionId);
        return new WorkingMemory(sessionId, persistenceManager);
    }
    
    /**
     * 添加交互记录到工作记忆
     * 
     * @param workingMemory 工作记忆实例
     * @param query 用户查询
     * @param response AI响应
     */
    public void addInteraction(WorkingMemory workingMemory, String query, String response) {
        workingMemory.addCurrentQuery(query);
        workingMemory.addTemporaryContext("lastResponse", response);
        log.debug("添加交互记录到工作记忆: query={}", query);
    }
    
    /**
     * 清理过期记忆
     */
    public void cleanupExpiredMemories() {
        // 委托给持久化管理器处理
        persistenceManager.cleanupExpiredWorkingMemory();
    }
    
    /**
     * 获取统计信息
     */
    public java.util.Map<String, Object> getStatistics() {
        return persistenceManager.getWorkingMemoryStatistics();
    }
}