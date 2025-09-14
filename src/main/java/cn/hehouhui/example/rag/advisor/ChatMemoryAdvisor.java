package cn.hehouhui.example.rag.advisor;

import cn.hehouhui.example.rag.memory.ElasticsearchChatMemoryProvider;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.Comparator;

/**
 * 聊天记忆Advisor
 * 负责管理会话历史记录，支持上下文感知的对话
 * 
 * @author HeHui
 * @date 2025-08-15
 */
@Component
public class ChatMemoryAdvisor implements CallAdvisor, Ordered {

    private static final Logger log = LoggerFactory.getLogger(ChatMemoryAdvisor.class);

    private final ElasticsearchChatMemoryProvider memoryProvider;
    private final EmbeddingModel embeddingModel;

    public ChatMemoryAdvisor(ElasticsearchChatMemoryProvider memoryProvider, EmbeddingModel embeddingModel) {
        this.memoryProvider = memoryProvider;
        this.embeddingModel = embeddingModel;
    }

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

    @Value("${rag.advisor.memory.relevance-enabled:true}")
    private boolean relevanceFilterEnabled;

    @Value("${rag.advisor.memory.relevance-threshold:0.7}")
    private double relevanceThreshold;

    @Value("${rag.advisor.memory.max-relevant-messages:10}")
    private int maxRelevantMessages;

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
        List<Message> allMessages = chatMemory.get(conversationId);
        
        // 限制历史消息数量
        List<Message> historyMessages = allMessages.size() > maxHistoryMessages 
            ? allMessages.subList(Math.max(0, allMessages.size() - maxHistoryMessages), allMessages.size())
            : allMessages;
            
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
        Map<String, Object> context = request.context();
        
        // 优先使用conversationId
        String conversationId = (String) context.get(CONVERSATION_ID_KEY);
        if (StringUtils.hasText(conversationId)) {
            return conversationId;
        }
        
        // 其次使用sessionId
        String sessionId = (String) context.get(SESSION_ID_KEY);
        if (StringUtils.hasText(sessionId)) {
            return sessionId;
        }
        
        // 最后尝试从用户消息中提取
        var userMessage = request.prompt().getUserMessage();
        if (userMessage != null) {
            return userMessage.getText(); // 简化实现，实际可能需要更复杂的逻辑
        }
        
        return null;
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

        // 构建包含历史消息的新提示
        var originalPrompt = originalRequest.prompt();
        var newPrompt = originalPrompt;
        
        // 如果有历史消息，将其添加到提示中
        if (!optimizedHistory.isEmpty()) {
            // 构建包含历史消息的新提示
            StringBuilder contextBuilder = new StringBuilder();
            contextBuilder.append("以下是之前的对话历史：\n");
            
            for (Message msg : optimizedHistory) {
                if (msg instanceof UserMessage) {
                    contextBuilder.append("用户: ").append(getMessageContent(msg)).append("\n");
                } else if (msg instanceof AssistantMessage) {
                    contextBuilder.append("助手: ").append(getMessageContent(msg)).append("\n");
                }
            }
            contextBuilder.append("\n请基于以上对话历史回答用户的问题。\n");
            
            // 增强系统消息
            newPrompt = originalPrompt.augmentSystemMessage(msg -> {
                String existingContent = msg != null ? msg.getText() : "";
                return new org.springframework.ai.chat.messages.SystemMessage(
                    existingContent + "\n" + contextBuilder.toString());
            });
        }

        // 创建增强的上下文
        Map<String, Object> enhancedContext = new HashMap<>(originalRequest.context());
        enhancedContext.put(MEMORY_CONTEXT_KEY, createMemoryContext(optimizedHistory, conversationId));

        return ChatClientRequest.builder()
                .prompt(newPrompt)
                .context(enhancedContext)
                .build();
    }

    /**
     * 优化历史消息
     */
    private List<Message> optimizeHistoryMessages(List<Message> historyMessages) {
        return optimizeHistoryMessages(historyMessages, null);
    }

    /**
     * 优化历史消息（支持相关性过滤）
     */
    private List<Message> optimizeHistoryMessages(List<Message> historyMessages, String currentQuery) {
        List<Message> candidates = new ArrayList<>();
        
        // 第一步：基础过滤
        for (Message message : historyMessages) {
            // 跳过系统消息（如果配置不包含）
            if (!includeSystemMessages && 
                message instanceof org.springframework.ai.chat.messages.SystemMessage) {
                continue;
            }
            candidates.add(message);
        }
        
        // 第二步：相关性过滤（如果启用且有当前查询）
        if (relevanceFilterEnabled && StringUtils.hasText(currentQuery) && !candidates.isEmpty()) {
            candidates = filterByRelevance(candidates, currentQuery);
        }
        
        // 第三步：Token限制优化
        List<Message> optimized = new ArrayList<>();
        int totalTokens = 0;
        
        // 从最新的消息开始，逆序添加直到达到token限制
        for (int i = candidates.size() - 1; i >= 0; i--) {
            Message message = candidates.get(i);
            int messageTokens = estimateTokenCount(getMessageContent(message));
            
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
     * 基于相关性过滤历史消息
     */
    private List<Message> filterByRelevance(List<Message> messages, String currentQuery) {
        try {
            // 获取当前查询的嵌入向量
            float[] queryEmbeddingArray = embeddingModel.embed(currentQuery);
            List<Double> queryEmbedding = new ArrayList<>();
            for (float f : queryEmbeddingArray) {
                queryEmbedding.add((double) f);
            }
            
            // 计算每条消息的相关性分数
            List<MessageWithScore> messagesWithScores = new ArrayList<>();
            
            for (Message message : messages) {
                String content = getMessageContent(message);
                if (StringUtils.hasText(content)) {
                    try {
                        float[] messageEmbeddingArray = embeddingModel.embed(content);
                        List<Double> messageEmbedding = new ArrayList<>();
                        for (float f : messageEmbeddingArray) {
                            messageEmbedding.add((double) f);
                        }
                        double similarity = calculateCosineSimilarity(queryEmbedding, messageEmbedding);
                        
                        if (similarity >= relevanceThreshold) {
                            messagesWithScores.add(new MessageWithScore(message, similarity));
                        }
                    } catch (Exception e) {
                        log.warn("计算消息嵌入向量失败，跳过该消息: {}", e.getMessage());
                    }
                }
            }
            
            // 按相关性分数排序并限制数量
            return messagesWithScores.stream()
                    .sorted(Comparator.comparingDouble(MessageWithScore::getScore).reversed())
                    .limit(maxRelevantMessages)
                    .map(MessageWithScore::getMessage)
                    .collect(Collectors.toList());
                    
        } catch (Exception e) {
            log.error("相关性过滤失败，返回原始消息列表: {}", e.getMessage());
            return messages;
        }
    }

    /**
     * 获取消息内容
     */
    private String getMessageContent(Message message) {
        if (message instanceof UserMessage) {
            return ((UserMessage) message).getText();
        } else if (message instanceof AssistantMessage) {
            return ((AssistantMessage) message).getText();
        } else if (message instanceof org.springframework.ai.chat.messages.SystemMessage) {
            return ((org.springframework.ai.chat.messages.SystemMessage) message).getText();
        }
        return "";
    }

    /**
     * 计算余弦相似度
     */
    private double calculateCosineSimilarity(List<Double> vectorA, List<Double> vectorB) {
        if (vectorA.size() != vectorB.size()) {
            throw new IllegalArgumentException("向量维度不匹配");
        }
        
        double dotProduct = 0.0;
        double normA = 0.0;
        double normB = 0.0;
        
        for (int i = 0; i < vectorA.size(); i++) {
            dotProduct += vectorA.get(i) * vectorB.get(i);
            normA += Math.pow(vectorA.get(i), 2);
            normB += Math.pow(vectorB.get(i), 2);
        }
        
        return dotProduct / (Math.sqrt(normA) * Math.sqrt(normB));
    }

    /**
     * 消息与分数的包装类
     */
    private static class MessageWithScore {
        private final Message message;
        private final double score;
        
        public MessageWithScore(Message message, double score) {
            this.message = message;
            this.score = score;
        }
        
        public Message getMessage() {
            return message;
        }
        
        public double getScore() {
            return score;
        }
    }

    /**
     * 保存对话到记忆
     */
    private void saveConversationToMemory(ChatMemory chatMemory, String conversationId, 
                                        ChatClientRequest request, ChatClientResponse response) {
        try {
            List<Message> newMessages = new ArrayList<>();
            
            // 保存用户消息
            var userMessage = request.prompt().getUserMessage();
            if (userMessage != null) {
                newMessages.add(new UserMessage(userMessage.getText()));
            }
            
            // 保存助手响应
            var chatResponse = response.chatResponse();
            if (chatResponse != null && chatResponse.getResult() != null) {
                AssistantMessage assistantMessage = chatResponse.getResult().getOutput();
                if (assistantMessage != null) {
                    newMessages.add(assistantMessage);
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
        try {
            // 在Spring AI 1.0.1中，直接返回原始响应
            // 元数据增强功能可以通过其他方式实现
            log.debug("聊天记忆处理完成: conversationId={}, historyMessages={}", 
                    conversationId, historyMessageCount);
            
            return originalResponse;
            
        } catch (Exception e) {
            log.error("增强响应失败: conversationId={}, error={}", 
                    conversationId, e.getMessage(), e);
            return originalResponse;
        }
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
                .mapToInt(msg -> estimateTokenCount(getMessageContent(msg)))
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
    private int estimateTokenCount(String text) {
        if (!StringUtils.hasText(text)) {
            return 0;
        }
        // 简单估算：平均每个token约4个字符
        return (int) Math.ceil(text.length() / 4.0);
    }

    /**
     * 获取记忆统计信息
     */
    public ChatMemoryStats getMemoryStats(String conversationId) {
        try {
            ChatMemory chatMemory = memoryProvider.getChatMemory(conversationId);
            List<Message> messages = chatMemory.get(conversationId);
            
            int userMessages = 0;
            int assistantMessages = 0;
            int systemMessages = 0;
            int totalTokens = 0;
            
            for (Message message : messages) {
                String content = getMessageContent(message);
                totalTokens += estimateTokenCount(content);
                
                if (message instanceof UserMessage) {
                    userMessages++;
                } else if (message instanceof AssistantMessage) {
                    assistantMessages++;
                } else if (message instanceof org.springframework.ai.chat.messages.SystemMessage) {
                    systemMessages++;
                }
            }
            
            return ChatMemoryStats.builder()
                    .conversationId(conversationId)
                    .totalMessages(messages.size())
                    .userMessages(userMessages)
                    .assistantMessages(assistantMessages)
                    .systemMessages(systemMessages)
                    .totalTokens(totalTokens)
                    .build();
                    
        } catch (Exception e) {
            log.error("获取记忆统计信息失败: conversationId={}, error={}", 
                    conversationId, e.getMessage(), e);
            return ChatMemoryStats.builder()
                    .conversationId(conversationId)
                    .build();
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