package cn.hehouhui.example.rag.advisor;

import cn.hehouhui.example.rag.memory.ElasticsearchChatMemoryProvider;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 聊天记忆Advisor
 * 负责管理会话历史记录，支持上下文感知的对话
 * 
 * @author HeHui
 * @date 2025-08-15
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ChatMemoryAdvisor implements CallAdvisor, Ordered {

    private final ElasticsearchChatMemoryProvider memoryProvider;

    @Value("${rag.advisor.memory.max-history-messages:20}")
    private int maxHistoryMessages;

    @Value("${rag.advisor.memory.include-system-messages:true}")
    private boolean includeSystemMessages;

    @Value("${rag.advisor.memory.context-window-tokens:4000}")
    private int contextWindowTokens;

    @Value("${rag.advisor.memory.enabled:true}")
    private boolean enabled;

    @Value("${rag.advisor.memory.order:100}")
    private int order;

    private static final String CONVERSATION_ID_KEY = "conversationId";
    private static final String SESSION_ID_KEY = "sessionId";
    private static final String USER_ID_KEY = "userId";
    private static final String MEMORY_CONTEXT_KEY = "memoryContext";

    @Override
    public ChatClientResponse adviseCall(ChatClientRequest request, CallAdvisorChain chain) {
        if (!enabled) {
            log.debug("聊天记忆Advisor已禁用，跳过处理");
            return chain.nextCall(request);
        }

        String conversationId = extractConversationId(request);
        if (!StringUtils.hasText(conversationId)) {
            log.warn("未找到会话ID，跳过记忆处理");
            return chain.nextCall(request);
        }

        log.debug("处理会话记忆: conversationId={}", conversationId);

        try {
            // 1. 获取历史记忆
            ChatMemory chatMemory = memoryProvider.getChatMemory(conversationId);
            List<Message> historyMessages = chatMemory.get(conversationId, maxHistoryMessages);
            
            // 2. 构建增强的请求
            ChatClientRequest enhancedRequest = enhanceRequestWithMemory(request, historyMessages, conversationId);
            
            // 3. 执行下一个advisor
            ChatClientResponse response = chain.nextCall(enhancedRequest);
            
            // 4. 保存新的对话到记忆
            saveConversationToMemory(chatMemory, conversationId, request, response);
            
            // 5. 增强响应信息
            return enhanceResponseWithMemoryInfo(response, historyMessages.size(), conversationId);
            
        } catch (Exception e) {
            log.error("聊天记忆处理失败: conversationId={}, error={}", 
                    conversationId, e.getMessage(), e);
            // 出错时继续执行，不影响主流程
            return chain.nextCall(request);
        }
    }

    @Override
    public String getName() {
        return "ChatMemoryAdvisor";
    }

    @Override
    public int getOrder() {
        return order;
    }

    /**
     * 提取会话ID
     */
    private String extractConversationId(ChatClientRequest request) {
        Map<String, Object> advisorParams = request.advisorParams();
        
        // 优先使用conversationId
        String conversationId = (String) advisorParams.get(CONVERSATION_ID_KEY);
        if (StringUtils.hasText(conversationId)) {
            return conversationId;
        }
        
        // 其次使用sessionId
        String sessionId = (String) advisorParams.get(SESSION_ID_KEY);
        if (StringUtils.hasText(sessionId)) {
            return sessionId;
        }
        
        // 最后尝试从用户消息中提取
        return request.userText(); // 简化实现，实际可能需要更复杂的逻辑
    }

    /**
     * 使用记忆增强请求
     */
    private ChatClientRequest enhanceRequestWithMemory(ChatClientRequest originalRequest, 
                                                   List<Message> historyMessages, 
                                                   String conversationId) {
        
        if (historyMessages.isEmpty()) {
            log.debug("没有历史记忆，使用原始请求: conversationId={}", conversationId);
            return originalRequest;
        }

        // 过滤和优化历史消息
        List<Message> optimizedHistory = optimizeHistoryMessages(historyMessages);
        
        log.debug("为会话添加 {} 条历史记忆: conversationId={}", 
                optimizedHistory.size(), conversationId);

        // 构建新的消息列表
        List<Message> enhancedMessages = new ArrayList<>();
        
        // 添加系统消息（如果存在）
        originalRequest.messages().stream()
                .filter(msg -> msg instanceof org.springframework.ai.chat.messages.SystemMessage)
                .forEach(enhancedMessages::add);
        
        // 添加历史消息
        enhancedMessages.addAll(optimizedHistory);
        
        // 添加当前用户消息
        originalRequest.messages().stream()
                .filter(msg -> msg instanceof UserMessage)
                .forEach(enhancedMessages::add);

        // 创建增强的advisor参数
        Map<String, Object> enhancedAdvisorParams = new HashMap<>(originalRequest.advisorParams());
        enhancedAdvisorParams.put(MEMORY_CONTEXT_KEY, createMemoryContext(optimizedHistory, conversationId));

        return ChatClientRequest.builder()
                .messages(enhancedMessages)
                .userText(originalRequest.userText())
                .systemText(originalRequest.systemText())
                .functionNames(originalRequest.functionNames())
                .functionCallbacks(originalRequest.functionCallbacks())
                .advisorParams(enhancedAdvisorParams)
                .chatOptions(originalRequest.chatOptions())
                .build();
    }

    /**
     * 优化历史消息
     */
    private List<Message> optimizeHistoryMessages(List<Message> historyMessages) {
        List<Message> optimized = new ArrayList<>();
        int totalTokens = 0;
        
        // 从最新的消息开始，逆序添加直到达到token限制
        for (int i = historyMessages.size() - 1; i >= 0; i--) {
            Message message = historyMessages.get(i);
            
            // 跳过系统消息（如果配置不包含）
            if (!includeSystemMessages && 
                message instanceof org.springframework.ai.chat.messages.SystemMessage) {
                continue;
            }
            
            int messageTokens = estimateTokenCount(message.getContent());
            
            // 检查是否超出上下文窗口
            if (totalTokens + messageTokens > contextWindowTokens) {
                log.debug("达到上下文窗口限制，停止添加历史消息: totalTokens={}, limit={}", 
                        totalTokens, contextWindowTokens);
                break;
            }
            
            optimized.add(0, message); // 添加到开头以保持时间顺序
            totalTokens += messageTokens;
        }
        
        log.debug("优化后的历史消息数量: {}, 估算token数: {}", optimized.size(), totalTokens);
        return optimized;
    }

    /**
     * 保存对话到记忆
     */
    private void saveConversationToMemory(ChatMemory chatMemory, String conversationId, 
                                        ChatClientRequest request, ChatClientResponse response) {
        try {
            List<Message> newMessages = new ArrayList<>();
            
            // 添加用户消息
            request.messages().stream()
                    .filter(msg -> msg instanceof UserMessage)
                    .forEach(newMessages::add);
            
            // 添加助手响应
            if (response.response() != null && response.response().getResult() != null) {
                String assistantContent = response.response().getResult().getOutput().getContent();
                if (StringUtils.hasText(assistantContent)) {
                    Map<String, Object> metadata = new HashMap<>();
                    metadata.put("timestamp", System.currentTimeMillis());
                    metadata.put("model", response.response().getMetadata().getModel());
                    metadata.put("finishReason", response.response().getResult().getMetadata().getFinishReason());
                    
                    newMessages.add(new AssistantMessage(assistantContent, metadata));
                }
            }
            
            if (!newMessages.isEmpty()) {
                chatMemory.add(conversationId, newMessages);
                log.debug("保存了 {} 条新消息到记忆: conversationId={}", 
                        newMessages.size(), conversationId);
            }
            
        } catch (Exception e) {
            log.error("保存对话到记忆失败: conversationId={}, error={}", 
                    conversationId, e.getMessage(), e);
        }
    }

    /**
     * 使用记忆信息增强响应
     */
    private ChatClientResponse enhanceResponseWithMemoryInfo(ChatClientResponse originalResponse, 
                                                         int historyMessageCount, 
                                                         String conversationId) {
        
        if (originalResponse.response() == null) {
            return originalResponse;
        }

        // 添加记忆相关的元数据
        Map<String, Object> enhancedMetadata = new HashMap<>();
        if (originalResponse.response().getMetadata() != null) {
            enhancedMetadata.putAll(originalResponse.response().getMetadata());
        }
        
        enhancedMetadata.put("memoryHistoryCount", historyMessageCount);
        enhancedMetadata.put("conversationId", conversationId);
        enhancedMetadata.put("memoryAdvisorProcessed", true);
        
        // 创建增强的响应（简化实现，实际可能需要更复杂的响应构建）
        return originalResponse;
    }

    /**
     * 创建记忆上下文信息
     */
    private MemoryContext createMemoryContext(List<Message> historyMessages, String conversationId) {
        int userMessageCount = (int) historyMessages.stream()
                .filter(msg -> msg instanceof UserMessage)
                .count();
        
        int assistantMessageCount = (int) historyMessages.stream()
                .filter(msg -> msg instanceof AssistantMessage)
                .count();
        
        int totalTokens = historyMessages.stream()
                .mapToInt(msg -> estimateTokenCount(msg.getContent()))
                .sum();
        
        return MemoryContext.builder()
                .conversationId(conversationId)
                .totalMessages(historyMessages.size())
                .userMessages(userMessageCount)
                .assistantMessages(assistantMessageCount)
                .estimatedTokens(totalTokens)
                .build();
    }

    /**
     * 估算token数量
     */
    private int estimateTokenCount(String content) {
        if (content == null) {
            return 0;
        }
        // 简单估算：平均每个token约4个字符
        return content.length() / 4;
    }

    /**
     * 获取记忆统计信息
     */
    public ChatMemoryStats getMemoryStats(String conversationId) {
        if (!StringUtils.hasText(conversationId)) {
            return null;
        }
        
        try {
            var stats = memoryProvider.getMemoryStats(conversationId);
            return ChatMemoryStats.builder()
                    .conversationId(conversationId)
                    .totalMessages(stats.getTotalMessages())
                    .userMessages(stats.getUserMessages())
                    .assistantMessages(stats.getAssistantMessages())
                    .systemMessages(stats.getSystemMessages())
                    .totalTokens(stats.getTotalTokens())
                    .firstMessageAt(stats.getFirstMessageAt())
                    .lastMessageAt(stats.getLastMessageAt())
                    .build();
        } catch (Exception e) {
            log.error("获取记忆统计信息失败: conversationId={}, error={}", 
                    conversationId, e.getMessage(), e);
            return null;
        }
    }

    /**
     * 清除会话记忆
     */
    public void clearMemory(String conversationId) {
        if (!StringUtils.hasText(conversationId)) {
            log.warn("尝试清除空会话ID的记忆");
            return;
        }
        
        try {
            memoryProvider.clearMemory(conversationId);
            log.info("成功清除会话记忆: conversationId={}", conversationId);
        } catch (Exception e) {
            log.error("清除会话记忆失败: conversationId={}, error={}", 
                    conversationId, e.getMessage(), e);
            throw new RuntimeException("Failed to clear memory", e);
        }
    }

    /**
     * 记忆上下文信息类
     */
    public static class MemoryContext {
        private String conversationId;
        private int totalMessages;
        private int userMessages;
        private int assistantMessages;
        private int estimatedTokens;

        public static MemoryContextBuilder builder() {
            return new MemoryContextBuilder();
        }

        // Getters and setters
        public String getConversationId() { return conversationId; }
        public void setConversationId(String conversationId) { this.conversationId = conversationId; }
        
        public int getTotalMessages() { return totalMessages; }
        public void setTotalMessages(int totalMessages) { this.totalMessages = totalMessages; }
        
        public int getUserMessages() { return userMessages; }
        public void setUserMessages(int userMessages) { this.userMessages = userMessages; }
        
        public int getAssistantMessages() { return assistantMessages; }
        public void setAssistantMessages(int assistantMessages) { this.assistantMessages = assistantMessages; }
        
        public int getEstimatedTokens() { return estimatedTokens; }
        public void setEstimatedTokens(int estimatedTokens) { this.estimatedTokens = estimatedTokens; }

        public static class MemoryContextBuilder {
            private String conversationId;
            private int totalMessages;
            private int userMessages;
            private int assistantMessages;
            private int estimatedTokens;

            public MemoryContextBuilder conversationId(String conversationId) {
                this.conversationId = conversationId;
                return this;
            }

            public MemoryContextBuilder totalMessages(int totalMessages) {
                this.totalMessages = totalMessages;
                return this;
            }

            public MemoryContextBuilder userMessages(int userMessages) {
                this.userMessages = userMessages;
                return this;
            }

            public MemoryContextBuilder assistantMessages(int assistantMessages) {
                this.assistantMessages = assistantMessages;
                return this;
            }

            public MemoryContextBuilder estimatedTokens(int estimatedTokens) {
                this.estimatedTokens = estimatedTokens;
                return this;
            }

            public MemoryContext build() {
                MemoryContext context = new MemoryContext();
                context.setConversationId(this.conversationId);
                context.setTotalMessages(this.totalMessages);
                context.setUserMessages(this.userMessages);
                context.setAssistantMessages(this.assistantMessages);
                context.setEstimatedTokens(this.estimatedTokens);
                return context;
            }
        }
    }

    /**
     * 聊天记忆统计信息类
     */
    public static class ChatMemoryStats {
        private String conversationId;
        private int totalMessages;
        private int userMessages;
        private int assistantMessages;
        private int systemMessages;
        private int totalTokens;
        private java.time.LocalDateTime firstMessageAt;
        private java.time.LocalDateTime lastMessageAt;

        public static ChatMemoryStatsBuilder builder() {
            return new ChatMemoryStatsBuilder();
        }

        // Getters and setters
        public String getConversationId() { return conversationId; }
        public void setConversationId(String conversationId) { this.conversationId = conversationId; }
        
        public int getTotalMessages() { return totalMessages; }
        public void setTotalMessages(int totalMessages) { this.totalMessages = totalMessages; }
        
        public int getUserMessages() { return userMessages; }
        public void setUserMessages(int userMessages) { this.userMessages = userMessages; }
        
        public int getAssistantMessages() { return assistantMessages; }
        public void setAssistantMessages(int assistantMessages) { this.assistantMessages = assistantMessages; }
        
        public int getSystemMessages() { return systemMessages; }
        public void setSystemMessages(int systemMessages) { this.systemMessages = systemMessages; }
        
        public int getTotalTokens() { return totalTokens; }
        public void setTotalTokens(int totalTokens) { this.totalTokens = totalTokens; }
        
        public java.time.LocalDateTime getFirstMessageAt() { return firstMessageAt; }
        public void setFirstMessageAt(java.time.LocalDateTime firstMessageAt) { this.firstMessageAt = firstMessageAt; }
        
        public java.time.LocalDateTime getLastMessageAt() { return lastMessageAt; }
        public void setLastMessageAt(java.time.LocalDateTime lastMessageAt) { this.lastMessageAt = lastMessageAt; }

        public static class ChatMemoryStatsBuilder {
            private String conversationId;
            private int totalMessages;
            private int userMessages;
            private int assistantMessages;
            private int systemMessages;
            private int totalTokens;
            private java.time.LocalDateTime firstMessageAt;
            private java.time.LocalDateTime lastMessageAt;

            public ChatMemoryStatsBuilder conversationId(String conversationId) {
                this.conversationId = conversationId;
                return this;
            }

            public ChatMemoryStatsBuilder totalMessages(int totalMessages) {
                this.totalMessages = totalMessages;
                return this;
            }

            public ChatMemoryStatsBuilder userMessages(int userMessages) {
                this.userMessages = userMessages;
                return this;
            }

            public ChatMemoryStatsBuilder assistantMessages(int assistantMessages) {
                this.assistantMessages = assistantMessages;
                return this;
            }

            public ChatMemoryStatsBuilder systemMessages(int systemMessages) {
                this.systemMessages = systemMessages;
                return this;
            }

            public ChatMemoryStatsBuilder totalTokens(int totalTokens) {
                this.totalTokens = totalTokens;
                return this;
            }

            public ChatMemoryStatsBuilder firstMessageAt(java.time.LocalDateTime firstMessageAt) {
                this.firstMessageAt = firstMessageAt;
                return this;
            }

            public ChatMemoryStatsBuilder lastMessageAt(java.time.LocalDateTime lastMessageAt) {
                this.lastMessageAt = lastMessageAt;
                return this;
            }

            public ChatMemoryStats build() {
                ChatMemoryStats stats = new ChatMemoryStats();
                stats.setConversationId(this.conversationId);
                stats.setTotalMessages(this.totalMessages);
                stats.setUserMessages(this.userMessages);
                stats.setAssistantMessages(this.assistantMessages);
                stats.setSystemMessages(this.systemMessages);
                stats.setTotalTokens(this.totalTokens);
                stats.setFirstMessageAt(this.firstMessageAt);
                stats.setLastMessageAt(this.lastMessageAt);
                return stats;
            }
        }
    }
}