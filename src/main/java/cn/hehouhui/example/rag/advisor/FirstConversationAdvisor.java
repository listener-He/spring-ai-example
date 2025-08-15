package cn.hehouhui.example.rag.advisor;

import cn.hehouhui.example.rag.memory.ElasticsearchChatMemoryProvider;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 首次对话Advisor
 * 处理用户首次对话的特殊逻辑，包括欢迎信息、用户画像建立等
 * 
 * @author HeHui
 * @date 2025-08-15
 */
@Component
@RequiredArgsConstructor
public class FirstConversationAdvisor implements CallAdvisor, Ordered {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(FirstConversationAdvisor.class);
    
    private final ElasticsearchChatMemoryProvider memoryProvider;

    @Value("${rag.advisor.first-conversation.enabled:true}")
    private boolean enabled;

    @Value("${rag.advisor.first-conversation.order:50}")
    private int order;

    @Value("${rag.advisor.first-conversation.welcome-message:欢迎使用智能助手！我是您的AI助手，很高兴为您服务。}")
    private String welcomeMessage;

    @Value("${rag.advisor.first-conversation.system-prompt:您是一个专业、友好的AI助手。这是用户与您的首次对话，请以热情和专业的态度回应用户。}")
    private String firstConversationSystemPrompt;

    @Value("${rag.advisor.first-conversation.collect-user-info:true}")
    private boolean collectUserInfo;

    @Value("${rag.advisor.first-conversation.show-capabilities:true}")
    private boolean showCapabilities;

    private static final String CONVERSATION_ID_KEY = "conversationId";
    private static final String SESSION_ID_KEY = "sessionId";
    private static final String USER_ID_KEY = "userId";
    private static final String FIRST_CONVERSATION_KEY = "firstConversation";
    private static final String USER_PROFILE_KEY = "userProfile";

    @Override
    public ChatClientResponse adviseCall(ChatClientRequest request, CallAdvisorChain chain) {
        if (!enabled) {
            log.debug("首次对话Advisor已禁用，跳过处理");
            return chain.nextCall(request);
        }

        String conversationId = extractConversationId(request);
        if (!StringUtils.hasText(conversationId)) {
            log.debug("未找到会话ID，跳过首次对话处理");
            return chain.nextCall(request);
        }

        try {
            // 检查是否为首次对话
            boolean isFirstConversation = checkIfFirstConversation(conversationId);
            
            if (!isFirstConversation) {
                log.debug("非首次对话，跳过处理: conversationId={}", conversationId);
                return chain.nextCall(request);
            }

            log.info("检测到首次对话，开始处理: conversationId={}", conversationId);

            // 增强请求以支持首次对话
            ChatClientRequest enhancedRequest = enhanceRequestForFirstConversation(request, conversationId);
            
            // 执行下一个advisor
            ChatClientResponse response = chain.nextCall(enhancedRequest);
            
            // 增强响应以包含首次对话信息
            return enhanceResponseForFirstConversation(response, conversationId);
            
        } catch (Exception e) {
            log.error("首次对话处理失败: conversationId={}, error={}", 
                    conversationId, e.getMessage(), e);
            // 出错时继续执行，不影响主流程
            return chain.nextCall(request);
        }
    }

    @Override
    public String getName() {
        return "FirstConversationAdvisor";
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
        
        return null;
    }

    /**
     * 检查是否为首次对话
     */
    private boolean checkIfFirstConversation(String conversationId) {
        try {
            // 检查是否有历史记录
            boolean hasMemory = memoryProvider.hasMemory(conversationId);
            
            if (hasMemory) {
                // 获取记忆统计信息
                var memoryStats = memoryProvider.getMemoryStats(conversationId);
                boolean isFirst = memoryStats.getTotalMessages() == 0;
                
                log.debug("会话记忆检查: conversationId={}, hasMemory={}, totalMessages={}, isFirst={}", 
                        conversationId, hasMemory, memoryStats.getTotalMessages(), isFirst);
                
                return isFirst;
            }
            
            log.debug("会话无历史记录，判定为首次对话: conversationId={}", conversationId);
            return true;
            
        } catch (Exception e) {
            log.warn("检查首次对话状态失败，默认为非首次对话: conversationId={}, error={}", 
                    conversationId, e.getMessage());
            return false;
        }
    }

    /**
     * 为首次对话增强请求
     */
    private ChatClientRequest enhanceRequestForFirstConversation(ChatClientRequest originalRequest, String conversationId) {
        List<Message> enhancedMessages = new ArrayList<>();
        
        // 添加首次对话系统提示
        String systemPrompt = buildFirstConversationSystemPrompt(originalRequest, conversationId);
        enhancedMessages.add(new SystemMessage(systemPrompt));
        
        // 添加原始系统消息（如果存在且不重复）
        originalRequest.prompt().getInstructions().stream()
                .filter(msg -> msg instanceof SystemMessage)
                .filter(msg -> !msg.getText().equals(systemPrompt))
                .forEach(enhancedMessages::add);
        
        // 添加用户消息
        if (originalRequest.prompt().getUserMessage() != null) {
            enhancedMessages.add(originalRequest.prompt().getUserMessage());
        }

        // 创建增强的上下文
        Map<String, Object> enhancedContext = new HashMap<>(originalRequest.context());
        enhancedContext.put(FIRST_CONVERSATION_KEY, true);
        enhancedContext.put("firstConversationTimestamp", LocalDateTime.now());
        
        // 添加用户画像信息（如果启用）
        if (collectUserInfo) {
            UserProfile userProfile = extractUserProfile(originalRequest);
            enhancedContext.put(USER_PROFILE_KEY, userProfile);
        }

        // 创建新的Prompt
        var newPrompt = originalRequest.prompt().augmentUserMessage(msg -> msg);
        newPrompt = newPrompt.augmentSystemMessage(msg -> new SystemMessage(systemPrompt));

        return ChatClientRequest.builder()
                .prompt(newPrompt)
                .context(enhancedContext)
                .build();
    }

    /**
     * 构建首次对话系统提示
     */
    private String buildFirstConversationSystemPrompt(ChatClientRequest request, String conversationId) {
        StringBuilder promptBuilder = new StringBuilder();
        
        // 基础系统提示
        promptBuilder.append(firstConversationSystemPrompt);
        
        // 添加时间信息
        String currentTime = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
        promptBuilder.append("\n\n当前时间: ").append(currentTime);
        
        // 添加会话信息
        promptBuilder.append("\n会话ID: ").append(conversationId);
        
        // 添加能力展示（如果启用）
        if (showCapabilities) {
            promptBuilder.append("\n\n我的主要能力包括：");
            promptBuilder.append("\n- 智能问答和知识检索");
            promptBuilder.append("\n- 文档分析和内容总结");
            promptBuilder.append("\n- 多轮对话和上下文理解");
            promptBuilder.append("\n- 专业领域咨询和建议");
        }
        
        // 添加用户信息收集提示（如果启用）
        if (collectUserInfo) {
            promptBuilder.append("\n\n为了更好地为您服务，我会在对话过程中了解您的需求和偏好。");
        }
        
        // 添加欢迎信息
        promptBuilder.append("\n\n").append(welcomeMessage);
        
        return promptBuilder.toString();
    }

    /**
     * 提取用户画像信息
     */
    private UserProfile extractUserProfile(ChatClientRequest request) {
        Map<String, Object> context = request.context();
        String userId = (String) context.get(USER_ID_KEY);
        
        // 从用户消息中分析用户特征
        String userMessage = request.prompt().getUserMessage() != null ? 
            request.prompt().getUserMessage().getText() : null;
        UserProfile.UserProfileBuilder profileBuilder = UserProfile.builder()
                .userId(userId)
                .firstInteractionTime(LocalDateTime.now());
        
        // 简单的用户意图分析
        if (userMessage != null) {
            profileBuilder.initialQuery(userMessage);
            
            // 分析查询类型
            String queryType = analyzeQueryType(userMessage);
            profileBuilder.queryType(queryType);
            
            // 分析用户偏好语言
            String preferredLanguage = analyzePreferredLanguage(userMessage);
            profileBuilder.preferredLanguage(preferredLanguage);
            
            // 分析专业领域
            String domain = analyzeDomain(userMessage);
            profileBuilder.domain(domain);
        }
        
        return profileBuilder.build();
    }

    /**
     * 分析查询类型
     */
    private String analyzeQueryType(String query) {
        if (query == null) return "unknown";
        
        String lowerQuery = query.toLowerCase();
        
        if (lowerQuery.contains("什么") || lowerQuery.contains("what") || lowerQuery.contains("how")) {
            return "question";
        } else if (lowerQuery.contains("帮我") || lowerQuery.contains("help") || lowerQuery.contains("请")) {
            return "request";
        } else if (lowerQuery.contains("分析") || lowerQuery.contains("analyze") || lowerQuery.contains("总结")) {
            return "analysis";
        } else {
            return "general";
        }
    }

    /**
     * 分析用户偏好语言
     */
    private String analyzePreferredLanguage(String query) {
        if (query == null) return "unknown";
        
        // 简单的语言检测
        boolean hasChinese = query.matches(".*[\u4e00-\u9fa5].*");
        boolean hasEnglish = query.matches(".*[a-zA-Z].*");
        
        if (hasChinese && !hasEnglish) {
            return "chinese";
        } else if (hasEnglish && !hasChinese) {
            return "english";
        } else if (hasChinese && hasEnglish) {
            return "mixed";
        } else {
            return "unknown";
        }
    }

    /**
     * 分析专业领域
     */
    private String analyzeDomain(String query) {
        if (query == null) return "general";
        
        String lowerQuery = query.toLowerCase();
        
        if (lowerQuery.contains("技术") || lowerQuery.contains("programming") || lowerQuery.contains("代码")) {
            return "technology";
        } else if (lowerQuery.contains("商业") || lowerQuery.contains("business") || lowerQuery.contains("市场")) {
            return "business";
        } else if (lowerQuery.contains("教育") || lowerQuery.contains("education") || lowerQuery.contains("学习")) {
            return "education";
        } else if (lowerQuery.contains("医疗") || lowerQuery.contains("health") || lowerQuery.contains("医学")) {
            return "healthcare";
        } else {
            return "general";
        }
    }

    /**
     * 为首次对话增强响应
     */
    private ChatClientResponse enhanceResponseForFirstConversation(ChatClientResponse originalResponse, String conversationId) {
        // 记录首次对话处理日志
        log.info("首次对话处理完成: conversationId={}", conversationId);
        
        // 在Spring AI 1.0.1中，直接返回原始响应
        // 元数据增强功能可以通过其他方式实现
        return originalResponse;
    }

    /**
     * 获取首次对话统计信息
     */
    public FirstConversationStats getFirstConversationStats() {
        // 这里可以实现统计逻辑，比如记录首次对话的数量、类型等
        return FirstConversationStats.builder()
                .totalFirstConversations(0) // 简化实现
                .todayFirstConversations(0)
                .averageFirstResponseTime(0.0)
                .build();
    }

    /**
     * 用户画像类
     */
    public static class UserProfile {
        private String userId;
        private LocalDateTime firstInteractionTime;
        private String initialQuery;
        private String queryType;
        private String preferredLanguage;
        private String domain;

        public static UserProfileBuilder builder() {
            return new UserProfileBuilder();
        }

        // Getters and setters
        public String getUserId() { return userId; }
        public void setUserId(String userId) { this.userId = userId; }
        
        public LocalDateTime getFirstInteractionTime() { return firstInteractionTime; }
        public void setFirstInteractionTime(LocalDateTime firstInteractionTime) { this.firstInteractionTime = firstInteractionTime; }
        
        public String getInitialQuery() { return initialQuery; }
        public void setInitialQuery(String initialQuery) { this.initialQuery = initialQuery; }
        
        public String getQueryType() { return queryType; }
        public void setQueryType(String queryType) { this.queryType = queryType; }
        
        public String getPreferredLanguage() { return preferredLanguage; }
        public void setPreferredLanguage(String preferredLanguage) { this.preferredLanguage = preferredLanguage; }
        
        public String getDomain() { return domain; }
        public void setDomain(String domain) { this.domain = domain; }

        public static class UserProfileBuilder {
            private String userId;
            private LocalDateTime firstInteractionTime;
            private String initialQuery;
            private String queryType;
            private String preferredLanguage;
            private String domain;

            public UserProfileBuilder userId(String userId) {
                this.userId = userId;
                return this;
            }

            public UserProfileBuilder firstInteractionTime(LocalDateTime firstInteractionTime) {
                this.firstInteractionTime = firstInteractionTime;
                return this;
            }

            public UserProfileBuilder initialQuery(String initialQuery) {
                this.initialQuery = initialQuery;
                return this;
            }

            public UserProfileBuilder queryType(String queryType) {
                this.queryType = queryType;
                return this;
            }

            public UserProfileBuilder preferredLanguage(String preferredLanguage) {
                this.preferredLanguage = preferredLanguage;
                return this;
            }

            public UserProfileBuilder domain(String domain) {
                this.domain = domain;
                return this;
            }

            public UserProfile build() {
                UserProfile profile = new UserProfile();
                profile.setUserId(this.userId);
                profile.setFirstInteractionTime(this.firstInteractionTime);
                profile.setInitialQuery(this.initialQuery);
                profile.setQueryType(this.queryType);
                profile.setPreferredLanguage(this.preferredLanguage);
                profile.setDomain(this.domain);
                return profile;
            }
        }
    }

    /**
     * 首次对话统计信息类
     */
    public static class FirstConversationStats {
        private int totalFirstConversations;
        private int todayFirstConversations;
        private double averageFirstResponseTime;

        public static FirstConversationStatsBuilder builder() {
            return new FirstConversationStatsBuilder();
        }

        // Getters and setters
        public int getTotalFirstConversations() { return totalFirstConversations; }
        public void setTotalFirstConversations(int totalFirstConversations) { this.totalFirstConversations = totalFirstConversations; }
        
        public int getTodayFirstConversations() { return todayFirstConversations; }
        public void setTodayFirstConversations(int todayFirstConversations) { this.todayFirstConversations = todayFirstConversations; }
        
        public double getAverageFirstResponseTime() { return averageFirstResponseTime; }
        public void setAverageFirstResponseTime(double averageFirstResponseTime) { this.averageFirstResponseTime = averageFirstResponseTime; }

        public static class FirstConversationStatsBuilder {
            private int totalFirstConversations;
            private int todayFirstConversations;
            private double averageFirstResponseTime;

            public FirstConversationStatsBuilder totalFirstConversations(int totalFirstConversations) {
                this.totalFirstConversations = totalFirstConversations;
                return this;
            }

            public FirstConversationStatsBuilder todayFirstConversations(int todayFirstConversations) {
                this.todayFirstConversations = todayFirstConversations;
                return this;
            }

            public FirstConversationStatsBuilder averageFirstResponseTime(double averageFirstResponseTime) {
                this.averageFirstResponseTime = averageFirstResponseTime;
                return this;
            }

            public FirstConversationStats build() {
                FirstConversationStats stats = new FirstConversationStats();
                stats.setTotalFirstConversations(this.totalFirstConversations);
                stats.setTodayFirstConversations(this.todayFirstConversations);
                stats.setAverageFirstResponseTime(this.averageFirstResponseTime);
                return stats;
            }
        }
    }
}