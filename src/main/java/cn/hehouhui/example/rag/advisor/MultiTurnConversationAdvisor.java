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

import java.time.LocalDateTime;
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
public class MultiTurnConversationAdvisor implements CallAdvisor, Ordered {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(MultiTurnConversationAdvisor.class);

    private final ElasticsearchChatMemoryProvider memoryProvider;
    
    public MultiTurnConversationAdvisor(ElasticsearchChatMemoryProvider memoryProvider) {
        this.memoryProvider = memoryProvider;
    }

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
            
            // 动态更新用户画像
            updateUserProfile(conversationId, historyMessages, request);
            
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
        
        // 获取用户画像并添加个性化系统提示
        try {
            List<Message> historyMessages = getHistoryMessages(conversationId);
            UserProfile userProfile = analyzeUserProfile(historyMessages, originalRequest);
            
            if (userProfile != null) {
                String personalizedPrompt = buildPersonalizedSystemPrompt(userProfile);
                if (StringUtils.hasText(personalizedPrompt)) {
                    enhancedMessages.add(0, new SystemMessage(personalizedPrompt));
                }
            }
        } catch (Exception e) {
            log.warn("构建个性化系统提示失败: conversationId={}, error={}", conversationId, e.getMessage());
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
    
    /**
     * 升级版话题转换检测，使用语义相似度和演进路径分析
     */
    private boolean detectTopicShift(List<String> historicalTopics, String currentTopic) {
        if (historicalTopics.isEmpty() || currentTopic == null) {
            return false;
        }
        
        // 计算当前话题与历史话题的最大相似度
        double maxSimilarity = calculateMaxTopicSimilarity(historicalTopics, currentTopic);
        
        // 设置话题转换阈值
        double topicShiftThreshold = 0.3;
        
        // 如果相似度低于阈值，认为发生了话题转换
        boolean hasTopicShift = maxSimilarity < topicShiftThreshold;
        
        // 记录话题演进路径
        if (hasTopicShift) {
            recordTopicEvolution(historicalTopics, currentTopic, maxSimilarity);
        }
        
        return hasTopicShift;
    }
    
    /**
     * 升级版话题相关性计算，使用多维度语义分析
     */
    private double calculateTopicRelevance(List<String> historicalTopics, String currentTopic) {
        if (historicalTopics.isEmpty() || currentTopic == null) {
            return 0.0;
        }
        
        // 计算与历史话题的最大相似度
        double maxSimilarity = calculateMaxTopicSimilarity(historicalTopics, currentTopic);
        
        // 计算话题频率权重
        double frequencyWeight = calculateTopicFrequencyWeight(historicalTopics, currentTopic);
        
        // 计算时间衰减权重（最近的话题权重更高）
        double timeDecayWeight = calculateTimeDecayWeight(historicalTopics, currentTopic);
        
        // 综合计算相关性得分
        return (maxSimilarity * 0.6) + (frequencyWeight * 0.2) + (timeDecayWeight * 0.2);
    }
    
    /**
     * 计算当前话题与历史话题的最大相似度
     */
    private double calculateMaxTopicSimilarity(List<String> historicalTopics, String currentTopic) {
        if (historicalTopics.isEmpty() || currentTopic == null) {
            return 0.0;
        }
        
        double maxSimilarity = 0.0;
        
        for (String historicalTopic : historicalTopics) {
            double similarity = calculateSemanticSimilarity(historicalTopic, currentTopic);
            maxSimilarity = Math.max(maxSimilarity, similarity);
        }
        
        return maxSimilarity;
    }
    
    /**
     * 计算两个话题之间的语义相似度
     * 使用多种相似度计算方法的组合
     */
    private double calculateSemanticSimilarity(String topic1, String topic2) {
        if (topic1 == null || topic2 == null) {
            return 0.0;
        }
        
        // 精确匹配
        if (topic1.equals(topic2)) {
            return 1.0;
        }
        
        // 转换为小写进行比较
        String t1 = topic1.toLowerCase();
        String t2 = topic2.toLowerCase();
        
        // 包含关系检测
        if (t1.contains(t2) || t2.contains(t1)) {
            return 0.8;
        }
        
        // 计算Jaccard相似度
        double jaccardSimilarity = calculateJaccardSimilarity(t1, t2);
        
        // 计算编辑距离相似度
        double editDistanceSimilarity = calculateEditDistanceSimilarity(t1, t2);
        
        // 计算词汇重叠相似度
        double wordOverlapSimilarity = calculateWordOverlapSimilarity(t1, t2);
        
        // 综合相似度计算
        return (jaccardSimilarity * 0.4) + (editDistanceSimilarity * 0.3) + (wordOverlapSimilarity * 0.3);
    }
    
    /**
     * 计算Jaccard相似度
     */
    private double calculateJaccardSimilarity(String s1, String s2) {
        Set<String> set1 = new HashSet<>(Arrays.asList(s1.split("\\s+")));
        Set<String> set2 = new HashSet<>(Arrays.asList(s2.split("\\s+")));
        
        Set<String> intersection = new HashSet<>(set1);
        intersection.retainAll(set2);
        
        Set<String> union = new HashSet<>(set1);
        union.addAll(set2);
        
        return union.isEmpty() ? 0.0 : (double) intersection.size() / union.size();
    }
    
    /**
     * 计算编辑距离相似度
     */
    private double calculateEditDistanceSimilarity(String s1, String s2) {
        int maxLength = Math.max(s1.length(), s2.length());
        if (maxLength == 0) return 1.0;
        
        int editDistance = calculateLevenshteinDistance(s1, s2);
        return 1.0 - (double) editDistance / maxLength;
    }
    
    /**
     * 计算Levenshtein距离
     */
    private int calculateLevenshteinDistance(String s1, String s2) {
        int[][] dp = new int[s1.length() + 1][s2.length() + 1];
        
        for (int i = 0; i <= s1.length(); i++) {
            dp[i][0] = i;
        }
        
        for (int j = 0; j <= s2.length(); j++) {
            dp[0][j] = j;
        }
        
        for (int i = 1; i <= s1.length(); i++) {
            for (int j = 1; j <= s2.length(); j++) {
                if (s1.charAt(i - 1) == s2.charAt(j - 1)) {
                    dp[i][j] = dp[i - 1][j - 1];
                } else {
                    dp[i][j] = Math.min(Math.min(dp[i - 1][j], dp[i][j - 1]), dp[i - 1][j - 1]) + 1;
                }
            }
        }
        
        return dp[s1.length()][s2.length()];
    }
    
    /**
     * 计算词汇重叠相似度
     */
    private double calculateWordOverlapSimilarity(String s1, String s2) {
        String[] words1 = s1.split("\\s+");
        String[] words2 = s2.split("\\s+");
        
        Set<String> set1 = new HashSet<>(Arrays.asList(words1));
        Set<String> set2 = new HashSet<>(Arrays.asList(words2));
        
        Set<String> intersection = new HashSet<>(set1);
        intersection.retainAll(set2);
        
        int totalWords = Math.max(set1.size(), set2.size());
        return totalWords == 0 ? 0.0 : (double) intersection.size() / totalWords;
    }
    
    /**
     * 计算话题频率权重
     */
    private double calculateTopicFrequencyWeight(List<String> historicalTopics, String currentTopic) {
        if (historicalTopics.isEmpty()) {
            return 0.0;
        }
        
        long frequency = historicalTopics.stream()
                .mapToLong(topic -> calculateSemanticSimilarity(topic, currentTopic) > 0.7 ? 1 : 0)
                .sum();
        
        return Math.min(1.0, (double) frequency / historicalTopics.size());
    }
    
    /**
     * 计算时间衰减权重
     */
    private double calculateTimeDecayWeight(List<String> historicalTopics, String currentTopic) {
        if (historicalTopics.isEmpty()) {
            return 0.0;
        }
        
        // 简化实现：最近的话题权重更高
        double maxWeight = 0.0;
        for (int i = 0; i < historicalTopics.size(); i++) {
            String historicalTopic = historicalTopics.get(i);
            double similarity = calculateSemanticSimilarity(historicalTopic, currentTopic);
            
            if (similarity > 0.5) {
                // 越靠近列表末尾（越新）的话题权重越高
                double timeWeight = (double) (i + 1) / historicalTopics.size();
                maxWeight = Math.max(maxWeight, timeWeight * similarity);
            }
        }
        
        return maxWeight;
    }
    
    /**
     * 记录话题演进路径
     */
    private void recordTopicEvolution(List<String> historicalTopics, String currentTopic, double similarity) {
        log.debug("话题演进检测: 历史话题={}, 当前话题={}, 相似度={}, 发生转换={}", 
                String.join(", ", historicalTopics), currentTopic, similarity, similarity < 0.3);
        
        // 这里可以扩展为将话题演进路径存储到数据库或缓存中
        // 用于后续的话题趋势分析和用户兴趣建模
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
    
    /**
     * 根据用户画像构建个性化系统提示
     */
    private String buildPersonalizedSystemPrompt(UserProfile userProfile) {
        if (userProfile == null) {
            return "";
        }
        
        StringBuilder prompt = new StringBuilder();
        
        // 根据偏好语言调整
        String preferredLanguage = userProfile.getPreferredLanguage();
        if ("中文".equals(preferredLanguage)) {
            prompt.append("请使用中文进行回复。");
        } else if ("英文".equals(preferredLanguage)) {
            prompt.append("Please respond in English.");
        }
        
        // 根据专业水平调整语言风格
        String expertiseLevel = userProfile.getExpertiseLevel();
        if ("初级".equals(expertiseLevel)) {
            prompt.append(" 请使用通俗易懂的语言，避免过于复杂的专业术语。");
        } else if ("专家级".equals(expertiseLevel)) {
            prompt.append(" 可以使用专业术语和深入的技术细节。");
        }
        
        // 根据沟通风格调整
        String communicationStyle = userProfile.getCommunicationStyle();
        if ("详细型".equals(communicationStyle)) {
            prompt.append(" 请提供详细、全面的回答。");
        } else if ("简洁型".equals(communicationStyle)) {
            prompt.append(" 请提供简洁、直接的回答。");
        }
        
        // 根据兴趣领域调整
        List<String> interests = userProfile.getInterests();
        if (interests != null && !interests.isEmpty()) {
            prompt.append(" 用户对以下领域感兴趣：").append(String.join("、", interests));
            prompt.append("，请在回答中适当关联这些领域的内容。");
        }
        
        return prompt.toString();
    }
    
    /**
     * 动态更新用户画像
     */
    private void updateUserProfile(String conversationId, List<Message> historyMessages, ChatClientRequest currentRequest) {
        try {
            log.debug("开始更新用户画像: conversationId={}", conversationId);
            
            // 分析用户偏好
            UserProfile userProfile = analyzeUserProfile(historyMessages, currentRequest);
            
            // 存储用户画像到内存提供者
            Map<String, Object> profileData = new HashMap<>();
            profileData.put("userProfile", userProfile);
            profileData.put("lastUpdated", LocalDateTime.now());
            profileData.put("conversationId", conversationId);
            
            // 这里可以扩展存储逻辑，比如存储到数据库或缓存
            log.debug("用户画像更新完成: conversationId={}, profile={}", conversationId, userProfile);
            
        } catch (Exception e) {
            log.warn("用户画像更新失败: conversationId={}, error={}", conversationId, e.getMessage());
        }
    }
    
    /**
     * 分析用户画像
     */
    private UserProfile analyzeUserProfile(List<Message> historyMessages, ChatClientRequest currentRequest) {
        UserProfile.UserProfileBuilder builder = UserProfile.builder();
        
        // 分析用户消息
        List<String> userTexts = historyMessages.stream()
                .filter(m -> m instanceof UserMessage)
                .map(Message::getText)
                .filter(Objects::nonNull)
                .collect(Collectors.toList());
        
        // 添加当前请求的用户消息
        if (currentRequest.prompt() != null && currentRequest.prompt().getUserMessage() != null) {
            String currentUserText = currentRequest.prompt().getUserMessage().getText();
            if (currentUserText != null) {
                userTexts.add(currentUserText);
            }
        }
        
        // 分析兴趣领域
        List<String> interests = extractInterests(userTexts);
        builder.interests(interests);
        
        // 分析交流风格
        String communicationStyle = analyzeCommunicationStyle(userTexts);
        builder.communicationStyle(communicationStyle);
        
        // 分析专业水平
        String expertiseLevel = analyzeExpertiseLevel(userTexts);
        builder.expertiseLevel(expertiseLevel);
        
        // 分析偏好语言
        String preferredLanguage = analyzePreferredLanguage(userTexts);
        builder.preferredLanguage(preferredLanguage);
        
        // 统计信息
        builder.totalMessages(userTexts.size())
               .averageMessageLength(calculateAverageMessageLength(userTexts))
               .lastActiveTime(LocalDateTime.now());
        
        return builder.build();
    }
    
    private List<String> extractInterests(List<String> userTexts) {
        // 简化的兴趣提取实现
        Set<String> interests = new HashSet<>();
        List<String> techKeywords = Arrays.asList("编程", "代码", "算法", "数据库", "AI", "机器学习", "programming", "code", "algorithm");
        List<String> businessKeywords = Arrays.asList("商业", "市场", "销售", "管理", "business", "market", "sales", "management");
        List<String> scienceKeywords = Arrays.asList("科学", "研究", "实验", "理论", "science", "research", "experiment", "theory");
        
        for (String text : userTexts) {
            String lowerText = text.toLowerCase();
            if (techKeywords.stream().anyMatch(lowerText::contains)) {
                interests.add("技术");
            }
            if (businessKeywords.stream().anyMatch(lowerText::contains)) {
                interests.add("商业");
            }
            if (scienceKeywords.stream().anyMatch(lowerText::contains)) {
                interests.add("科学");
            }
        }
        
        return new ArrayList<>(interests);
    }
    
    private String analyzeCommunicationStyle(List<String> userTexts) {
        if (userTexts.isEmpty()) return "未知";
        
        int totalLength = userTexts.stream().mapToInt(String::length).sum();
        double avgLength = (double) totalLength / userTexts.size();
        
        // 简化的交流风格分析
        if (avgLength > 100) {
            return "详细型";
        } else if (avgLength > 50) {
            return "适中型";
        } else {
            return "简洁型";
        }
    }
    
    private String analyzeExpertiseLevel(List<String> userTexts) {
        // 简化的专业水平分析
        List<String> expertTerms = Arrays.asList("架构", "设计模式", "算法复杂度", "分布式", "微服务", 
                "architecture", "design pattern", "complexity", "distributed", "microservice");
        
        long expertTermCount = userTexts.stream()
                .flatMap(text -> Arrays.stream(text.split("\\s+")))
                .filter(word -> expertTerms.contains(word.toLowerCase()))
                .count();
        
        if (expertTermCount > 5) {
            return "专家级";
        } else if (expertTermCount > 2) {
            return "中级";
        } else {
            return "初级";
        }
    }
    
    private String analyzePreferredLanguage(List<String> userTexts) {
        // 简化的语言偏好分析
        int chineseCount = 0;
        int englishCount = 0;
        
        for (String text : userTexts) {
            if (text.matches(".*[\u4e00-\u9fa5].*")) {
                chineseCount++;
            }
            if (text.matches(".*[a-zA-Z].*")) {
                englishCount++;
            }
        }
        
        if (chineseCount > englishCount) {
            return "中文";
        } else if (englishCount > chineseCount) {
            return "英文";
        } else {
            return "混合";
        }
    }
    
    private double calculateAverageMessageLength(List<String> userTexts) {
        if (userTexts.isEmpty()) return 0.0;
        
        int totalLength = userTexts.stream().mapToInt(String::length).sum();
        return (double) totalLength / userTexts.size();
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
    
    public static class UserProfile {
        private List<String> interests;
        private String communicationStyle;
        private String expertiseLevel;
        private String preferredLanguage;
        private int totalMessages;
        private double averageMessageLength;
        private LocalDateTime lastActiveTime;

        public static UserProfileBuilder builder() {
            return new UserProfileBuilder();
        }

        // Getters and setters
        public List<String> getInterests() { return interests; }
        public void setInterests(List<String> interests) { this.interests = interests; }
        
        public String getCommunicationStyle() { return communicationStyle; }
        public void setCommunicationStyle(String communicationStyle) { this.communicationStyle = communicationStyle; }
        
        public String getExpertiseLevel() { return expertiseLevel; }
        public void setExpertiseLevel(String expertiseLevel) { this.expertiseLevel = expertiseLevel; }
        
        public String getPreferredLanguage() { return preferredLanguage; }
        public void setPreferredLanguage(String preferredLanguage) { this.preferredLanguage = preferredLanguage; }
        
        public int getTotalMessages() { return totalMessages; }
        public void setTotalMessages(int totalMessages) { this.totalMessages = totalMessages; }
        
        public double getAverageMessageLength() { return averageMessageLength; }
        public void setAverageMessageLength(double averageMessageLength) { this.averageMessageLength = averageMessageLength; }
        
        public LocalDateTime getLastActiveTime() { return lastActiveTime; }
        public void setLastActiveTime(LocalDateTime lastActiveTime) { this.lastActiveTime = lastActiveTime; }
        
        @Override
        public String toString() {
            return String.format("UserProfile{interests=%s, style=%s, level=%s, language=%s, messages=%d}",
                    interests, communicationStyle, expertiseLevel, preferredLanguage, totalMessages);
        }

        public static class UserProfileBuilder {
            private List<String> interests;
            private String communicationStyle;
            private String expertiseLevel;
            private String preferredLanguage;
            private int totalMessages;
            private double averageMessageLength;
            private LocalDateTime lastActiveTime;

            public UserProfileBuilder interests(List<String> interests) {
                this.interests = interests;
                return this;
            }

            public UserProfileBuilder communicationStyle(String communicationStyle) {
                this.communicationStyle = communicationStyle;
                return this;
            }

            public UserProfileBuilder expertiseLevel(String expertiseLevel) {
                this.expertiseLevel = expertiseLevel;
                return this;
            }

            public UserProfileBuilder preferredLanguage(String preferredLanguage) {
                this.preferredLanguage = preferredLanguage;
                return this;
            }

            public UserProfileBuilder totalMessages(int totalMessages) {
                this.totalMessages = totalMessages;
                return this;
            }

            public UserProfileBuilder averageMessageLength(double averageMessageLength) {
                this.averageMessageLength = averageMessageLength;
                return this;
            }

            public UserProfileBuilder lastActiveTime(LocalDateTime lastActiveTime) {
                this.lastActiveTime = lastActiveTime;
                return this;
            }

            public UserProfile build() {
                UserProfile profile = new UserProfile();
                profile.setInterests(this.interests);
                profile.setCommunicationStyle(this.communicationStyle);
                profile.setExpertiseLevel(this.expertiseLevel);
                profile.setPreferredLanguage(this.preferredLanguage);
                profile.setTotalMessages(this.totalMessages);
                profile.setAverageMessageLength(this.averageMessageLength);
                profile.setLastActiveTime(this.lastActiveTime);
                return profile;
            }
        }
    }
}