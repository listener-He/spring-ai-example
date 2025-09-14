package cn.hehouhui.example.rag.context.memory;

import cn.hehouhui.example.rag.context.persistence.ContextPersistenceManager;
import cn.hehouhui.example.rag.context.persistence.model.EpisodicMemoryData;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.document.Document;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * 情节记忆
 * 存储对话历史、时序信息和上下文演进轨迹
 * 基于上下文工程理论中的情节记忆模型实现
 * 支持MySQL关系型数据库持久化存储
 * 
 * @author HeHui
 * @date 2025-01-15
 */
@Component
public class EpisodicMemory {
    
    private final String conversationId;
    private LocalDateTime lastUpdated;
    
    @Autowired
    private ContextPersistenceManager persistenceManager;
    
    public EpisodicMemory(String conversationId) {
        this.conversationId = conversationId;
        this.lastUpdated = LocalDateTime.now();
    }
    
    public EpisodicMemory(String conversationId, ContextPersistenceManager persistenceManager) {
        this.conversationId = conversationId;
        this.persistenceManager = persistenceManager;
        this.lastUpdated = LocalDateTime.now();
    }
    
    /**
     * 记录新的对话回合
     */
    public void recordConversationTurn(String turnId, Message userMessage, Message assistantMessage, 
                                     List<Document> retrievedDocuments, String contextSummary) {
        recordConversationTurn(turnId, userMessage, assistantMessage, retrievedDocuments, contextSummary, null);
    }
    
    /**
     * 记录新的对话回合（支持持久化）
     */
    public void recordConversationTurn(String turnId, Message userMessage, Message assistantMessage, 
                                     List<Document> retrievedDocuments, String contextSummary, String userId) {
        this.lastUpdated = LocalDateTime.now();
        
        // 直接持久化存储，不使用内存缓存
        if (userId != null && persistenceManager != null) {
            try {
                 EpisodicMemoryData data = new EpisodicMemoryData();
                 data.setUserId(userId);
                 data.setConversationId(conversationId);
                 data.setEpisodeType("conversation_turn");
                 data.setContent(userMessage.getText() + " -> " + assistantMessage.getText());
                 
                 // 使用metadata存储额外信息
                 Map<String, Object> metadata = new HashMap<>();
                 metadata.put("turnId", turnId);
                 metadata.put("query", userMessage.getText());
                 metadata.put("response", assistantMessage.getText());
                 metadata.put("contextSummary", contextSummary);
                 metadata.put("timestamp", LocalDateTime.now());
                 data.setMetadata(metadata);
                 
                 persistenceManager.saveEpisodicMemory(userId, conversationId, data);
             } catch (Exception e) {
                System.err.println("Failed to persist episodic memory: " + e.getMessage());
             }
         }
    }
    
    /**
     * 获取相关历史对话
     */
    public List<ConversationTurn> getRelevantHistory(String currentQuery, int maxTurns) {
        // 基于持久化存储的简化实现
        return new ArrayList<>(); // 实际应通过persistenceManager查询
    }
    
    /**
     * 获取上下文演进轨迹
     */
    public List<ContextEvolution> getContextEvolutionPath() {
        // 基于持久化存储的简化实现
        return new ArrayList<>(); // 实际应通过persistenceManager查询
    }
    
    /**
     * 检测话题转换
     */
    public TopicShift detectTopicShift(String currentQuery) {
        // 基于持久化存储的简化实现
        return new TopicShift(false, Collections.emptyList(), Collections.emptyList(), 0.0);
    }
    
    /**
     * 获取对话模式分析
     */
    public ConversationPattern analyzeConversationPattern() {
        // 基于持久化存储的简化实现
        return new ConversationPattern("初始阶段", Collections.emptyList(), 0);
    }
    
    /**
     * 获取时序上下文
     */
    public String getTemporalContext(int lookbackTurns) {
        // 基于持久化存储的简化实现
        return ""; // 实际应通过persistenceManager查询
    }
    
    /**
     * 估算token数量
     */
    public int getEstimatedTokens() {
        // 基于持久化存储的简化实现
        return 0; // 实际应通过persistenceManager查询
    }
    
    /**
     * 获取情节记忆摘要
     */
    public String getSummary() {
        // 基于持久化存储的简化实现
        return "对话回合数: 0\n情节数量: 0\n"; // 实际应通过persistenceManager查询
    }
    
    // ========== 私有方法 ==========
    
    private List<String> extractKeyTopics(String text) {
        // 简单的关键词提取逻辑
        // 在实际应用中，可以使用更复杂的NLP技术
        return Arrays.stream(text.split("\\s+"))
                .filter(word -> word.length() > 2)
                .map(String::toLowerCase)
                .distinct()
                .limit(5)
                .collect(Collectors.toList());
    }
    
    private void recordContextEvolution(String turnId, String contextSummary) {
        // 基于持久化存储的简化实现
        // 实际应通过persistenceManager保存上下文演进
    }
    
    private double calculateTopicSimilarity(List<String> topics1, List<String> topics2) {
        if (topics1.isEmpty() || topics2.isEmpty()) {
            return 0.0;
        }
        
        Set<String> set1 = new HashSet<>(topics1);
        Set<String> set2 = new HashSet<>(topics2);
        
        Set<String> intersection = new HashSet<>(set1);
        intersection.retainAll(set2);
        
        Set<String> union = new HashSet<>(set1);
        union.addAll(set2);
        
        return union.isEmpty() ? 0.0 : (double) intersection.size() / union.size();
    }
    
    private double calculateRecencyScore(LocalDateTime timestamp) {
        long hoursAgo = java.time.Duration.between(timestamp, LocalDateTime.now()).toHours();
        return Math.exp(-hoursAgo / 24.0); // 24小时衰减
    }
    
    private double calculateContextRelevance(String query, String contextSummary) {
        if (contextSummary == null || contextSummary.isEmpty()) {
            return 0.0;
        }
        
        List<String> queryWords = Arrays.asList(query.toLowerCase().split("\\s+"));
        List<String> contextWords = Arrays.asList(contextSummary.toLowerCase().split("\\s+"));
        
        long commonWords = queryWords.stream()
                .filter(contextWords::contains)
                .count();
        
        return queryWords.isEmpty() ? 0.0 : (double) commonWords / queryWords.size();
    }
    
    private String detectPatternType(List<Episode> episodes) {
        // 简单的模式检测逻辑
        if (episodes.size() < 2) {
            return "单次询问";
        }
        
        // 检查是否是深入探讨模式
        boolean isDeepDive = true;
        List<String> firstTopics = episodes.get(0).getKeyTopics();
        
        for (int i = 1; i < episodes.size(); i++) {
            List<String> currentTopics = episodes.get(i).getKeyTopics();
            if (calculateTopicSimilarity(firstTopics, currentTopics) < 0.3) {
                isDeepDive = false;
                break;
            }
        }
        
        if (isDeepDive) {
            return "深入探讨";
        }
        
        // 检查是否是话题跳转模式
        int topicShifts = 0;
        for (int i = 1; i < episodes.size(); i++) {
            List<String> prevTopics = episodes.get(i - 1).getKeyTopics();
            List<String> currentTopics = episodes.get(i).getKeyTopics();
            if (calculateTopicSimilarity(prevTopics, currentTopics) < 0.5) {
                topicShifts++;
            }
        }
        
        if (topicShifts >= episodes.size() / 2) {
            return "话题跳转";
        }
        
        return "混合模式";
    }
    
    private List<String> extractPatternFeatures(List<Episode> episodes) {
        List<String> features = new ArrayList<>();
        
        // 分析查询长度趋势
        double avgQueryLength = episodes.stream()
                .mapToInt(e -> e.getUserQuery().length())
                .average()
                .orElse(0.0);
        
        if (avgQueryLength > 100) {
            features.add("详细查询");
        } else if (avgQueryLength < 30) {
            features.add("简短查询");
        }
        
        // 分析时间间隔
        if (episodes.size() > 1) {
            long avgInterval = 0;
            for (int i = 1; i < episodes.size(); i++) {
                avgInterval += java.time.Duration.between(
                    episodes.get(i - 1).getTimestamp(),
                    episodes.get(i).getTimestamp()
                ).toMinutes();
            }
            avgInterval /= (episodes.size() - 1);
            
            if (avgInterval < 2) {
                features.add("快速连续");
            } else if (avgInterval > 30) {
                features.add("间隔较长");
            }
        }
        
        return features;
    }
    
    private int calculatePatternStrength(List<Episode> episodes) {
        // 简单的强度计算
        return Math.min(episodes.size() * 20, 100);
    }
    
    private void cleanupEpisodes() {
        // 基于持久化存储的简化实现
        // 实际应通过persistenceManager清理过期数据
    }
    
    private String truncateText(String text, int maxLength) {
        if (text == null || text.length() <= maxLength) {
            return text;
        }
        return text.substring(0, maxLength) + "...";
    }
    
    private int estimateTokenCount(String text) {
        return text != null ? text.length() / 4 : 0;
    }
    
    // ========== Getter方法 ==========
    
    public String getConversationId() {
        return conversationId;
    }
    
    public LocalDateTime getLastUpdated() {
        return lastUpdated;
    }
    
    public int getEpisodeCount() {
        return 0; // 实际应通过persistenceManager查询
    }
    
    public int getConversationTurnCount() {
        return 0; // 实际应通过persistenceManager查询
    }
    
    // ========== 内部类 ==========
    
    /**
     * 情节
     */
    public static class Episode {
        private final String turnId;
        private final String userQuery;
        private final String assistantResponse;
        private final List<String> keyTopics;
        private final LocalDateTime timestamp;
        
        public Episode(String turnId, String userQuery, String assistantResponse, 
                      List<String> keyTopics, LocalDateTime timestamp) {
            this.turnId = turnId;
            this.userQuery = userQuery;
            this.assistantResponse = assistantResponse;
            this.keyTopics = new ArrayList<>(keyTopics);
            this.timestamp = timestamp;
        }
        
        // Getters
        public String getTurnId() { return turnId; }
        public String getUserQuery() { return userQuery; }
        public String getAssistantResponse() { return assistantResponse; }
        public List<String> getKeyTopics() { return new ArrayList<>(keyTopics); }
        public LocalDateTime getTimestamp() { return timestamp; }
    }
    
    /**
     * 对话回合
     */
    public static class ConversationTurn {
        private final String turnId;
        private final Message userMessage;
        private final Message assistantMessage;
        private final List<Document> retrievedDocuments;
        private final String contextSummary;
        private final LocalDateTime timestamp;
        
        public ConversationTurn(String turnId, Message userMessage, Message assistantMessage,
                               List<Document> retrievedDocuments, String contextSummary, LocalDateTime timestamp) {
            this.turnId = turnId;
            this.userMessage = userMessage;
            this.assistantMessage = assistantMessage;
            this.retrievedDocuments = new ArrayList<>(retrievedDocuments);
            this.contextSummary = contextSummary;
            this.timestamp = timestamp;
        }
        
        // Getters
        public String getTurnId() { return turnId; }
        public Message getUserMessage() { return userMessage; }
        public Message getAssistantMessage() { return assistantMessage; }
        public List<Document> getRetrievedDocuments() { return new ArrayList<>(retrievedDocuments); }
        public String getContextSummary() { return contextSummary; }
        public LocalDateTime getTimestamp() { return timestamp; }
    }
    
    /**
     * 上下文演进
     */
    public static class ContextEvolution {
        private final String turnId;
        private final String contextSnapshot;
        private final LocalDateTime timestamp;
        
        public ContextEvolution(String turnId, String contextSnapshot, LocalDateTime timestamp) {
            this.turnId = turnId;
            this.contextSnapshot = contextSnapshot;
            this.timestamp = timestamp;
        }
        
        // Getters
        public String getTurnId() { return turnId; }
        public String getContextSnapshot() { return contextSnapshot; }
        public LocalDateTime getTimestamp() { return timestamp; }
    }
    
    /**
     * 话题转换
     */
    public static class TopicShift {
        private final boolean hasShift;
        private final List<String> previousTopics;
        private final List<String> currentTopics;
        private final double similarity;
        
        public TopicShift(boolean hasShift, List<String> previousTopics, 
                         List<String> currentTopics, double similarity) {
            this.hasShift = hasShift;
            this.previousTopics = new ArrayList<>(previousTopics);
            this.currentTopics = new ArrayList<>(currentTopics);
            this.similarity = similarity;
        }
        
        // Getters
        public boolean hasShift() { return hasShift; }
        public List<String> getPreviousTopics() { return new ArrayList<>(previousTopics); }
        public List<String> getCurrentTopics() { return new ArrayList<>(currentTopics); }
        public double getSimilarity() { return similarity; }
    }
    
    /**
     * 对话模式
     */
    public static class ConversationPattern {
        private final String patternType;
        private final List<String> features;
        private final int strength;
        
        public ConversationPattern(String patternType, List<String> features, int strength) {
            this.patternType = patternType;
            this.features = new ArrayList<>(features);
            this.strength = strength;
        }
        
        // Getters
        public String getPatternType() { return patternType; }
        public List<String> getFeatures() { return new ArrayList<>(features); }
        public int getStrength() { return strength; }
    }
}