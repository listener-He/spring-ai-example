package cn.hehouhui.example.rag.advisor;

import cn.hehouhui.example.rag.memory.ElasticsearchChatMemoryProvider;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.*;
import java.util.stream.Collectors;

/**
 * 多轮对话Advisor
 * 处理多轮对话的上下文管理、话题跟踪和对话优化
 * 
 * @author HeHui
 * @date 2025-08-15
 */
@Component
@RequiredArgsConstructor
public class MultiTurnConversationAdvisor implements CallAdvisor, Ordered {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(MultiTurnConversationAdvisor.class);

    private final ElasticsearchChatMemoryProvider memoryProvider;

    @Value("${rag.advisor.multi-turn.enabled:true}")
    private boolean enabled;

    @Value("${rag.advisor.multi-turn.order:75}")
    private int order;

    @Value("${rag.advisor.multi-turn.context-window-turns:10}")
    private int contextWindowTurns;

    @Value("${rag.advisor.multi-turn.topic-tracking.enabled:true}")
    private boolean topicTrackingEnabled;

    @Value("${rag.advisor.multi-turn.context-compression.enabled:true}")
    private boolean contextCompressionEnabled;

    @Value("${rag.advisor.multi-turn.reference-resolution.enabled:true}")
    private boolean referenceResolutionEnabled;

    @Value("${rag.advisor.multi-turn.min-turns-for-activation:2}")
    private int minTurnsForActivation;

    private static final String CONVERSATION_ID_KEY = "conversationId";
    private static final String SESSION_ID_KEY = "sessionId";
    private static final String MULTI_TURN_CONTEXT_KEY = "multiTurnContext";
    private static final String TOPIC_CONTEXT_KEY = "topicContext";
    private static final String REFERENCE_CONTEXT_KEY = "referenceContext";

    @Override
    public ChatClientResponse adviseCall(ChatClientRequest request, CallAdvisorChain chain) {
        if (!enabled) {
            log.debug("多轮对话Advisor已禁用，跳过处理");
            return chain.nextCall(request);
        }

        String conversationId = extractConversationId(request);
        if (!StringUtils.hasText(conversationId)) {
            log.debug("未找到会话ID，跳过多轮对话处理");
            return chain.nextCall(request);
        }

        try {
            // 获取会话统计信息
            var memoryStats = memoryProvider.getMemoryStats(conversationId);
            int totalTurns = (memoryStats.getUserMessages() + memoryStats.getAssistantMessages()) / 2;
            
            // 检查是否需要激活多轮对话处理
            if (totalTurns < minTurnsForActivation) {
                log.debug("对话轮次不足，跳过多轮对话处理: conversationId={}, turns={}", 
                        conversationId, totalTurns);
                return chain.nextCall(request);
            }

            log.debug("处理多轮对话: conversationId={}, turns={}", conversationId, totalTurns);

            // 获取历史对话上下文
            List<Message> historyMessages = getHistoryMessages(conversationId);
            
            // 分析对话上下文
            MultiTurnContext context = analyzeMultiTurnContext(historyMessages, request);
            
            // 增强请求
            ChatClientRequest enhancedRequest = enhanceRequestForMultiTurn(request, context, conversationId);
            
            // 执行下一个advisor
            ChatClientResponse response = chain.nextCall(enhancedRequest);
            
            // 增强响应
            return enhanceResponseForMultiTurn(response, context, conversationId);
            
        } catch (Exception e) {
            log.error("多轮对话处理失败: conversationId={}, error={}", 
                    conversationId, e.getMessage(), e);
            // 出错时继续执行，不影响主流程
            return chain.nextCall(request);
        }
    }

    @Override
    public String getName() {
        return "MultiTurnConversationAdvisor";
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
        if (context == null) {
            log.debug("未找到advisor上下文参数");
            return null;
        }
        
        String conversationId = (String) context.get(CONVERSATION_ID_KEY);
        if (StringUtils.hasText(conversationId)) {
            return conversationId;
        }
        
        String sessionId = (String) context.get(SESSION_ID_KEY);
        if (StringUtils.hasText(sessionId)) {
            return sessionId;
        }
        
        return null;
    }

    /**
     * 获取历史消息
     */
    private List<Message> getHistoryMessages(String conversationId) {
        try {
            var chatMemory = memoryProvider.getChatMemory(conversationId);
            return chatMemory.get(String.valueOf(contextWindowTurns * 2)); // 每轮包含用户和助手消息
        } catch (Exception e) {
            log.warn("获取历史消息失败: conversationId={}, error={}", 
                    conversationId, e.getMessage());
            return Collections.emptyList();
        }
    }

    /**
     * 分析多轮对话上下文
     */
    private MultiTurnContext analyzeMultiTurnContext(List<Message> historyMessages, ChatClientRequest currentRequest) {
        MultiTurnContext.MultiTurnContextBuilder contextBuilder = MultiTurnContext.builder();
        
        // 基础统计
        int userMessages = (int) historyMessages.stream().filter(m -> m instanceof UserMessage).count();
        int assistantMessages = (int) historyMessages.stream().filter(m -> m instanceof AssistantMessage).count();
        int totalTurns = Math.min(userMessages, assistantMessages);
        
        contextBuilder.totalTurns(totalTurns)
                     .userMessages(userMessages)
                     .assistantMessages(assistantMessages);
        
        // 话题跟踪
        if (topicTrackingEnabled) {
            TopicContext topicContext = analyzeTopicContext(historyMessages, currentRequest);
            contextBuilder.topicContext(topicContext);
        }
        
        // 引用解析
        if (referenceResolutionEnabled) {
            ReferenceContext referenceContext = analyzeReferenceContext(historyMessages, currentRequest);
            contextBuilder.referenceContext(referenceContext);
        }
        
        // 上下文压缩
        if (contextCompressionEnabled) {
            List<Message> compressedMessages = compressContext(historyMessages);
            contextBuilder.compressedMessages(compressedMessages);
        }
        
        return contextBuilder.build();
    }

    /**
     * 分析话题上下文
     */
    private TopicContext analyzeTopicContext(List<Message> historyMessages, ChatClientRequest currentRequest) {
        TopicContext.TopicContextBuilder builder = TopicContext.builder();
        
        // 提取历史话题
        List<String> historicalTopics = extractTopicsFromMessages(historyMessages);
        builder.historicalTopics(historicalTopics);
        
        // 分析当前话题
        String currentTopic = extractTopicFromRequest(currentRequest);
        builder.currentTopic(currentTopic);
        
        // 检测话题转换
        boolean topicShift = detectTopicShift(historicalTopics, currentTopic);
        builder.topicShift(topicShift);
        
        // 计算话题相关性
        double topicRelevance = calculateTopicRelevance(historicalTopics, currentTopic);
        builder.topicRelevance(topicRelevance);
        
        return builder.build();
    }

    /**
     * 分析引用上下文
     */
    private ReferenceContext analyzeReferenceContext(List<Message> historyMessages, ChatClientRequest currentRequest) {
        ReferenceContext.ReferenceContextBuilder builder = ReferenceContext.builder();
        
        String currentQuery = currentRequest.prompt().getUserMessage().getText();
        if (currentQuery == null) {
            return builder.build();
        }
        
        // 检测代词引用
        List<String> pronouns = detectPronouns(currentQuery);
        builder.pronouns(pronouns);
        
        // 检测指示词引用
        List<String> demonstratives = detectDemonstratives(currentQuery);
        builder.demonstratives(demonstratives);
        
        // 解析引用对象
        Map<String, String> resolvedReferences = resolveReferences(historyMessages, pronouns, demonstratives);
        builder.resolvedReferences(resolvedReferences);
        
        // 检测是否需要引用解析
        boolean needsResolution = !pronouns.isEmpty() || !demonstratives.isEmpty();
        builder.needsResolution(needsResolution);
        
        return builder.build();
    }

    /**
     * 压缩上下文
     */
    private List<Message> compressContext(List<Message> historyMessages) {
        if (historyMessages.size() <= contextWindowTurns * 2) {
            return historyMessages;
        }
        
        // 保留最近的消息
        List<Message> recentMessages = historyMessages.subList(
                Math.max(0, historyMessages.size() - contextWindowTurns * 2), 
                historyMessages.size());
        
        // 可以在这里实现更复杂的压缩逻辑，比如摘要生成
        log.debug("上下文压缩: 原始消息数={}, 压缩后消息数={}", 
                historyMessages.size(), recentMessages.size());
        
        return recentMessages;
    }

    /**
     * 为多轮对话增强请求
     */
    private ChatClientRequest enhanceRequestForMultiTurn(ChatClientRequest originalRequest, 
                                                     MultiTurnContext context, 
                                                     String conversationId) {
        
        List<Message> enhancedMessages = new ArrayList<>();
        if (originalRequest.prompt() != null && originalRequest.prompt().getInstructions() != null) {
            enhancedMessages.addAll(originalRequest.prompt().getInstructions());
        }
        
        // 添加多轮对话系统提示
        if (context.getTopicContext() != null && context.getTopicContext().isTopicShift()) {
            String topicShiftPrompt = buildTopicShiftPrompt(context.getTopicContext());
            enhancedMessages.add(0, new SystemMessage(topicShiftPrompt));
        }
        
        // 添加引用解析信息
        if (context.getReferenceContext() != null && context.getReferenceContext().isNeedsResolution()) {
            String referencePrompt = buildReferenceResolutionPrompt(context.getReferenceContext());
            enhancedMessages.add(0, new SystemMessage(referencePrompt));
        }
        
        // 创建增强的advisor参数
        Map<String, Object> enhancedContext = new HashMap<>();
        if (originalRequest.context() != null) {
            enhancedContext.putAll(originalRequest.context());
        }
        enhancedContext.put(MULTI_TURN_CONTEXT_KEY, context);
        enhancedContext.put("multiTurnProcessed", true);
        
        // 添加话题和引用上下文到advisor参数中
        if (context.getTopicContext() != null) {
            enhancedContext.put(TOPIC_CONTEXT_KEY, context.getTopicContext());
        }
        if (context.getReferenceContext() != null) {
            enhancedContext.put(REFERENCE_CONTEXT_KEY, context.getReferenceContext());
        }
        
        return ChatClientRequest.builder()
                .prompt(originalRequest.prompt())
                .context(enhancedContext)
                .build();
    }

    /**
     * 为多轮对话增强响应
     */
    private ChatClientResponse enhanceResponseForMultiTurn(ChatClientResponse originalResponse, 
                                                       MultiTurnContext context, 
                                                       String conversationId) {
        
        // 在Spring AI 1.0.1中，直接返回原始响应
        // 元数据增强功能可以通过其他方式实现
        log.debug("多轮对话处理完成: conversationId={}, totalTurns={}", 
                conversationId, context.getTotalTurns());
        
        return originalResponse;
    }

    // 辅助方法实现
    
    private List<String> extractTopicsFromMessages(List<Message> messages) {
        return messages.stream()
                .map(Message::getText)
                .filter(Objects::nonNull)
                .map(this::extractTopicKeywords)
                .flatMap(List::stream)
                .distinct()
                .collect(Collectors.toList());
    }
    
    private List<String> extractTopicKeywords(String content) {
        // 简化的关键词提取实现
        return Arrays.stream(content.split("\\s+"))
                .filter(word -> word.length() > 2)
                .limit(5)
                .collect(Collectors.toList());
    }
    
    private String extractTopicFromRequest(ChatClientRequest request) {
        String userText = request.prompt().getUserMessage() != null ? 
                request.prompt().getUserMessage().getText() : null;
        if (userText == null) return "unknown";
        
        // 简化的话题提取
        List<String> keywords = extractTopicKeywords(userText);
        return keywords.isEmpty() ? "general" : keywords.get(0);
    }
    
    private boolean detectTopicShift(List<String> historicalTopics, String currentTopic) {
        if (historicalTopics.isEmpty() || currentTopic == null) {
            return false;
        }
        
        // 简化的话题转换检测
        return !historicalTopics.contains(currentTopic);
    }
    
    private double calculateTopicRelevance(List<String> historicalTopics, String currentTopic) {
        if (historicalTopics.isEmpty() || currentTopic == null) {
            return 0.0;
        }
        
        // 简化的相关性计算
        return historicalTopics.contains(currentTopic) ? 1.0 : 0.0;
    }
    
    private List<String> detectPronouns(String text) {
        List<String> pronouns = Arrays.asList("它", "他", "她", "这", "那", "这个", "那个", "it", "this", "that", "he", "she");
        return pronouns.stream()
                .filter(text::contains)
                .collect(Collectors.toList());
    }
    
    private List<String> detectDemonstratives(String text) {
        List<String> demonstratives = Arrays.asList("上面", "前面", "刚才", "之前", "above", "previous", "earlier");
        return demonstratives.stream()
                .filter(text::contains)
                .collect(Collectors.toList());
    }
    
    private Map<String, String> resolveReferences(List<Message> historyMessages, 
                                                 List<String> pronouns, 
                                                 List<String> demonstratives) {
        Map<String, String> resolved = new HashMap<>();
        
        // 简化的引用解析实现
        if (!historyMessages.isEmpty()) {
            Message lastMessage = historyMessages.get(historyMessages.size() - 1);
            String lastContent = lastMessage.getText();
            
            for (String pronoun : pronouns) {
                resolved.put(pronoun, "refers to: " + (lastContent.length() > 50 ? 
                        lastContent.substring(0, 50) + "..." : lastContent));
            }
        }
        
        return resolved;
    }
    
    private String buildTopicShiftPrompt(TopicContext topicContext) {
        return String.format("检测到话题转换。当前话题: %s，历史话题: %s。请注意上下文的连贯性。",
                topicContext.getCurrentTopic(), 
                String.join(", ", topicContext.getHistoricalTopics()));
    }
    
    private String buildReferenceResolutionPrompt(ReferenceContext referenceContext) {
        StringBuilder prompt = new StringBuilder("检测到引用表达，请注意解析上下文引用：");
        
        if (!referenceContext.getPronouns().isEmpty()) {
            prompt.append("\n代词: ").append(String.join(", ", referenceContext.getPronouns()));
        }
        
        if (!referenceContext.getDemonstratives().isEmpty()) {
            prompt.append("\n指示词: ").append(String.join(", ", referenceContext.getDemonstratives()));
        }
        
        return prompt.toString();
    }

    // 内部类定义
    
    public static class MultiTurnContext {
        private int totalTurns;
        private int userMessages;
        private int assistantMessages;
        private TopicContext topicContext;
        private ReferenceContext referenceContext;
        private List<Message> compressedMessages;

        public static MultiTurnContextBuilder builder() {
            return new MultiTurnContextBuilder();
        }

        // Getters and setters
        public int getTotalTurns() { return totalTurns; }
        public void setTotalTurns(int totalTurns) { this.totalTurns = totalTurns; }
        
        public int getUserMessages() { return userMessages; }
        public void setUserMessages(int userMessages) { this.userMessages = userMessages; }
        
        public int getAssistantMessages() { return assistantMessages; }
        public void setAssistantMessages(int assistantMessages) { this.assistantMessages = assistantMessages; }
        
        public TopicContext getTopicContext() { return topicContext; }
        public void setTopicContext(TopicContext topicContext) { this.topicContext = topicContext; }
        
        public ReferenceContext getReferenceContext() { return referenceContext; }
        public void setReferenceContext(ReferenceContext referenceContext) { this.referenceContext = referenceContext; }
        
        public List<Message> getCompressedMessages() { return compressedMessages; }
        public void setCompressedMessages(List<Message> compressedMessages) { this.compressedMessages = compressedMessages; }

        public static class MultiTurnContextBuilder {
            private int totalTurns;
            private int userMessages;
            private int assistantMessages;
            private TopicContext topicContext;
            private ReferenceContext referenceContext;
            private List<Message> compressedMessages;

            public MultiTurnContextBuilder totalTurns(int totalTurns) {
                this.totalTurns = totalTurns;
                return this;
            }

            public MultiTurnContextBuilder userMessages(int userMessages) {
                this.userMessages = userMessages;
                return this;
            }

            public MultiTurnContextBuilder assistantMessages(int assistantMessages) {
                this.assistantMessages = assistantMessages;
                return this;
            }

            public MultiTurnContextBuilder topicContext(TopicContext topicContext) {
                this.topicContext = topicContext;
                return this;
            }

            public MultiTurnContextBuilder referenceContext(ReferenceContext referenceContext) {
                this.referenceContext = referenceContext;
                return this;
            }

            public MultiTurnContextBuilder compressedMessages(List<Message> compressedMessages) {
                this.compressedMessages = compressedMessages;
                return this;
            }

            public MultiTurnContext build() {
                MultiTurnContext context = new MultiTurnContext();
                context.setTotalTurns(this.totalTurns);
                context.setUserMessages(this.userMessages);
                context.setAssistantMessages(this.assistantMessages);
                context.setTopicContext(this.topicContext);
                context.setReferenceContext(this.referenceContext);
                context.setCompressedMessages(this.compressedMessages);
                return context;
            }
        }
    }

    public static class TopicContext {
        private List<String> historicalTopics;
        private String currentTopic;
        private boolean topicShift;
        private double topicRelevance;

        public static TopicContextBuilder builder() {
            return new TopicContextBuilder();
        }

        // Getters and setters
        public List<String> getHistoricalTopics() { return historicalTopics; }
        public void setHistoricalTopics(List<String> historicalTopics) { this.historicalTopics = historicalTopics; }
        
        public String getCurrentTopic() { return currentTopic; }
        public void setCurrentTopic(String currentTopic) { this.currentTopic = currentTopic; }
        
        public boolean isTopicShift() { return topicShift; }
        public void setTopicShift(boolean topicShift) { this.topicShift = topicShift; }
        
        public double getTopicRelevance() { return topicRelevance; }
        public void setTopicRelevance(double topicRelevance) { this.topicRelevance = topicRelevance; }

        public static class TopicContextBuilder {
            private List<String> historicalTopics;
            private String currentTopic;
            private boolean topicShift;
            private double topicRelevance;

            public TopicContextBuilder historicalTopics(List<String> historicalTopics) {
                this.historicalTopics = historicalTopics;
                return this;
            }

            public TopicContextBuilder currentTopic(String currentTopic) {
                this.currentTopic = currentTopic;
                return this;
            }

            public TopicContextBuilder topicShift(boolean topicShift) {
                this.topicShift = topicShift;
                return this;
            }

            public TopicContextBuilder topicRelevance(double topicRelevance) {
                this.topicRelevance = topicRelevance;
                return this;
            }

            public TopicContext build() {
                TopicContext context = new TopicContext();
                context.setHistoricalTopics(this.historicalTopics);
                context.setCurrentTopic(this.currentTopic);
                context.setTopicShift(this.topicShift);
                context.setTopicRelevance(this.topicRelevance);
                return context;
            }
        }
    }

    public static class ReferenceContext {
        private List<String> pronouns;
        private List<String> demonstratives;
        private Map<String, String> resolvedReferences;
        private boolean needsResolution;

        public static ReferenceContextBuilder builder() {
            return new ReferenceContextBuilder();
        }

        // Getters and setters
        public List<String> getPronouns() { return pronouns; }
        public void setPronouns(List<String> pronouns) { this.pronouns = pronouns; }
        
        public List<String> getDemonstratives() { return demonstratives; }
        public void setDemonstratives(List<String> demonstratives) { this.demonstratives = demonstratives; }
        
        public Map<String, String> getResolvedReferences() { return resolvedReferences; }
        public void setResolvedReferences(Map<String, String> resolvedReferences) { this.resolvedReferences = resolvedReferences; }
        
        public boolean isNeedsResolution() { return needsResolution; }
        public void setNeedsResolution(boolean needsResolution) { this.needsResolution = needsResolution; }

        public static class ReferenceContextBuilder {
            private List<String> pronouns;
            private List<String> demonstratives;
            private Map<String, String> resolvedReferences;
            private boolean needsResolution;

            public ReferenceContextBuilder pronouns(List<String> pronouns) {
                this.pronouns = pronouns;
                return this;
            }

            public ReferenceContextBuilder demonstratives(List<String> demonstratives) {
                this.demonstratives = demonstratives;
                return this;
            }

            public ReferenceContextBuilder resolvedReferences(Map<String, String> resolvedReferences) {
                this.resolvedReferences = resolvedReferences;
                return this;
            }

            public ReferenceContextBuilder needsResolution(boolean needsResolution) {
                this.needsResolution = needsResolution;
                return this;
            }

            public ReferenceContext build() {
                ReferenceContext context = new ReferenceContext();
                context.setPronouns(this.pronouns);
                context.setDemonstratives(this.demonstratives);
                context.setResolvedReferences(this.resolvedReferences);
                context.setNeedsResolution(this.needsResolution);
                return context;
            }
        }
    }
}