package cn.hehouhui.example.rag.context.router;

import cn.hehouhui.example.rag.context.memory.WorkingMemory;
import cn.hehouhui.example.rag.context.memory.SemanticMemory;
import cn.hehouhui.example.rag.context.memory.EpisodicMemory;
import org.springframework.ai.document.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 上下文路由器
 * 基于上下文工程理论实现智能的上下文路由决策
 * 根据查询类型、复杂度和历史模式选择最优的上下文策略
 * 
 * @author HeHui
 * @date 2025-01-15
 */
public class ContextRouter {
    
    private static final Logger log = LoggerFactory.getLogger(ContextRouter.class);
    
    private final int maxTokenLimit;
    private final double complexityThreshold;
    private final double noveltyThreshold;
    
    public ContextRouter(int maxTokenLimit, double complexityThreshold, double noveltyThreshold) {
        this.maxTokenLimit = maxTokenLimit;
        this.complexityThreshold = complexityThreshold;
        this.noveltyThreshold = noveltyThreshold;
    }
    
    /**
     * 执行上下文路由决策
     */
    public RoutingDecision route(String query, WorkingMemory workingMemory, 
                                SemanticMemory semanticMemory, EpisodicMemory episodicMemory) {
        
        log.debug("开始上下文路由决策: query={}", query);
        
        // 分析查询特征
        QueryAnalysis queryAnalysis = analyzeQuery(query);
        
        // 分析记忆状态
        MemoryState memoryState = analyzeMemoryState(workingMemory, semanticMemory, episodicMemory);
        
        // 检测话题转换
        TopicShiftAnalysis topicShift = analyzeTopicShift(query, episodicMemory);
        
        // 计算路由策略
        RoutingStrategy strategy = calculateRoutingStrategy(queryAnalysis, memoryState, topicShift);
        
        // 生成路由决策
        RoutingDecision decision = generateRoutingDecision(strategy, queryAnalysis, memoryState);
        
        log.debug("上下文路由决策完成: strategy={}, tokenBudget={}", 
                 decision.getStrategy(), decision.getTokenBudget());
        
        return decision;
    }
    
    /**
     * 分析查询特征
     */
    private QueryAnalysis analyzeQuery(String query) {
        // 计算查询复杂度
        double complexity = calculateQueryComplexity(query);
        
        // 识别查询类型
        QueryType queryType = identifyQueryType(query);
        
        // 提取关键概念
        List<String> keyConcepts = extractKeyConcepts(query);
        
        // 检测意图
        List<String> intents = detectIntents(query);
        
        return new QueryAnalysis(complexity, queryType, keyConcepts, intents);
    }
    
    /**
     * 分析记忆状态
     */
    private MemoryState analyzeMemoryState(WorkingMemory workingMemory, 
                                          SemanticMemory semanticMemory, 
                                          EpisodicMemory episodicMemory) {
        
        // 计算各层记忆的token使用情况
        int workingMemoryTokens = workingMemory.getEstimatedTokens();
        int semanticMemoryTokens = semanticMemory.getEstimatedTokens();
        int episodicMemoryTokens = episodicMemory.getEstimatedTokens();
        
        int totalTokens = workingMemoryTokens + semanticMemoryTokens + episodicMemoryTokens;
        double tokenUtilization = (double) totalTokens / maxTokenLimit;
        
        // 分析记忆质量
        double workingMemoryQuality = assessWorkingMemoryQuality(workingMemory);
        double semanticMemoryQuality = assessSemanticMemoryQuality(semanticMemory);
        double episodicMemoryQuality = assessEpisodicMemoryQuality(episodicMemory);
        
        return new MemoryState(
            workingMemoryTokens, semanticMemoryTokens, episodicMemoryTokens,
            tokenUtilization, workingMemoryQuality, semanticMemoryQuality, episodicMemoryQuality
        );
    }
    
    /**
     * 分析话题转换
     */
    private TopicShiftAnalysis analyzeTopicShift(String query, EpisodicMemory episodicMemory) {
        EpisodicMemory.TopicShift topicShift = episodicMemory.detectTopicShift(query);
        
        ShiftType shiftType = ShiftType.NONE;
        double shiftIntensity = 0.0;
        
        if (topicShift.hasShift()) {
            shiftIntensity = 1.0 - topicShift.getSimilarity();
            
            if (shiftIntensity > 0.8) {
                shiftType = ShiftType.MAJOR;
            } else if (shiftIntensity > 0.5) {
                shiftType = ShiftType.MODERATE;
            } else {
                shiftType = ShiftType.MINOR;
            }
        }
        
        return new TopicShiftAnalysis(shiftType, shiftIntensity, 
                                    topicShift.getPreviousTopics(), topicShift.getCurrentTopics());
    }
    
    /**
     * 计算路由策略
     */
    private RoutingStrategy calculateRoutingStrategy(QueryAnalysis queryAnalysis, 
                                                   MemoryState memoryState, 
                                                   TopicShiftAnalysis topicShift) {
        
        // 基于查询复杂度的策略选择
        if (queryAnalysis.getComplexity() > complexityThreshold) {
            // 复杂查询需要更多上下文
            if (memoryState.getTokenUtilization() > 0.8) {
                return RoutingStrategy.HIERARCHICAL_COMPRESSION;
            } else {
                return RoutingStrategy.COMPREHENSIVE;
            }
        }
        
        // 基于话题转换的策略选择
        if (topicShift.getShiftType() == ShiftType.MAJOR) {
            return RoutingStrategy.CONTEXT_RESET;
        } else if (topicShift.getShiftType() == ShiftType.MODERATE) {
            return RoutingStrategy.SELECTIVE_RETENTION;
        }
        
        // 基于查询类型的策略选择
        switch (queryAnalysis.getQueryType()) {
            case FACTUAL:
                return RoutingStrategy.SEMANTIC_FOCUSED;
            case CONVERSATIONAL:
                return RoutingStrategy.EPISODIC_FOCUSED;
            case ANALYTICAL:
                return RoutingStrategy.COMPREHENSIVE;
            case CREATIVE:
                return RoutingStrategy.WORKING_MEMORY_FOCUSED;
            default:
                return RoutingStrategy.BALANCED;
        }
    }
    
    /**
     * 生成路由决策
     */
    private RoutingDecision generateRoutingDecision(RoutingStrategy strategy, 
                                                   QueryAnalysis queryAnalysis, 
                                                   MemoryState memoryState) {
        
        // 计算token预算分配
        TokenAllocation tokenAllocation = calculateTokenAllocation(strategy, memoryState);
        
        // 确定上下文优先级
        List<ContextPriority> priorities = determineContextPriorities(strategy, queryAnalysis);
        
        // 设置压缩策略
        CompressionStrategy compressionStrategy = determineCompressionStrategy(strategy, memoryState);
        
        // 计算置信度
        double confidence = calculateDecisionConfidence(strategy, queryAnalysis, memoryState);
        
        return new RoutingDecision(
            strategy, tokenAllocation, priorities, compressionStrategy, 
            confidence, LocalDateTime.now()
        );
    }
    
    // ========== 辅助方法 ==========
    
    private double calculateQueryComplexity(String query) {
        // 基于多个因素计算查询复杂度
        double lengthFactor = Math.min(query.length() / 200.0, 1.0);
        double questionMarkCount = query.chars().filter(c -> c == '?').count();
        double keywordDensity = countComplexKeywords(query) / (double) query.split("\\s+").length;
        
        return (lengthFactor * 0.3 + Math.min(questionMarkCount / 3.0, 1.0) * 0.3 + keywordDensity * 0.4);
    }
    
    private int countComplexKeywords(String query) {
        String[] complexKeywords = {"如何", "为什么", "分析", "比较", "评估", "解释", "详细", "深入"};
        String lowerQuery = query.toLowerCase();
        
        return (int) Arrays.stream(complexKeywords)
                .filter(lowerQuery::contains)
                .count();
    }
    
    private QueryType identifyQueryType(String query) {
        String lowerQuery = query.toLowerCase();
        
        if (lowerQuery.contains("什么是") || lowerQuery.contains("定义") || lowerQuery.contains("概念")) {
            return QueryType.FACTUAL;
        } else if (lowerQuery.contains("如何") || lowerQuery.contains("怎么") || lowerQuery.contains("步骤")) {
            return QueryType.PROCEDURAL;
        } else if (lowerQuery.contains("分析") || lowerQuery.contains("比较") || lowerQuery.contains("评估")) {
            return QueryType.ANALYTICAL;
        } else if (lowerQuery.contains("创建") || lowerQuery.contains("设计") || lowerQuery.contains("想象")) {
            return QueryType.CREATIVE;
        } else {
            return QueryType.CONVERSATIONAL;
        }
    }
    
    private List<String> extractKeyConcepts(String query) {
        // 简单的概念提取
        return Arrays.stream(query.split("\\s+"))
                .filter(word -> word.length() > 2)
                .map(String::toLowerCase)
                .distinct()
                .limit(10)
                .collect(Collectors.toList());
    }
    
    private List<String> detectIntents(String query) {
        List<String> intents = new ArrayList<>();
        String lowerQuery = query.toLowerCase();
        
        if (lowerQuery.contains("搜索") || lowerQuery.contains("查找")) {
            intents.add("search");
        }
        if (lowerQuery.contains("解释") || lowerQuery.contains("说明")) {
            intents.add("explain");
        }
        if (lowerQuery.contains("比较") || lowerQuery.contains("对比")) {
            intents.add("compare");
        }
        if (lowerQuery.contains("推荐") || lowerQuery.contains("建议")) {
            intents.add("recommend");
        }
        
        return intents;
    }
    
    private double assessWorkingMemoryQuality(WorkingMemory workingMemory) {
        // 基于文档相关性和新鲜度评估工作记忆质量
        return 0.8; // 简化实现
    }
    
    private double assessSemanticMemoryQuality(SemanticMemory semanticMemory) {
        // 基于概念覆盖度和知识完整性评估语义记忆质量
        return 0.7; // 简化实现
    }
    
    private double assessEpisodicMemoryQuality(EpisodicMemory episodicMemory) {
        // 基于对话连贯性和历史相关性评估情节记忆质量
        return 0.6; // 简化实现
    }
    
    private TokenAllocation calculateTokenAllocation(RoutingStrategy strategy, MemoryState memoryState) {
        int availableTokens = maxTokenLimit;
        
        switch (strategy) {
            case WORKING_MEMORY_FOCUSED:
                return new TokenAllocation(
                    (int) (availableTokens * 0.7), 
                    (int) (availableTokens * 0.2), 
                    (int) (availableTokens * 0.1)
                );
            case SEMANTIC_FOCUSED:
                return new TokenAllocation(
                    (int) (availableTokens * 0.3), 
                    (int) (availableTokens * 0.6), 
                    (int) (availableTokens * 0.1)
                );
            case EPISODIC_FOCUSED:
                return new TokenAllocation(
                    (int) (availableTokens * 0.2), 
                    (int) (availableTokens * 0.2), 
                    (int) (availableTokens * 0.6)
                );
            case COMPREHENSIVE:
                return new TokenAllocation(
                    (int) (availableTokens * 0.4), 
                    (int) (availableTokens * 0.3), 
                    (int) (availableTokens * 0.3)
                );
            default:
                return new TokenAllocation(
                    (int) (availableTokens * 0.5), 
                    (int) (availableTokens * 0.25), 
                    (int) (availableTokens * 0.25)
                );
        }
    }
    
    private List<ContextPriority> determineContextPriorities(RoutingStrategy strategy, QueryAnalysis queryAnalysis) {
        List<ContextPriority> priorities = new ArrayList<>();
        
        switch (strategy) {
            case WORKING_MEMORY_FOCUSED:
                priorities.add(new ContextPriority("working_memory", 1.0));
                priorities.add(new ContextPriority("semantic_memory", 0.5));
                priorities.add(new ContextPriority("episodic_memory", 0.3));
                break;
            case SEMANTIC_FOCUSED:
                priorities.add(new ContextPriority("semantic_memory", 1.0));
                priorities.add(new ContextPriority("working_memory", 0.7));
                priorities.add(new ContextPriority("episodic_memory", 0.4));
                break;
            case EPISODIC_FOCUSED:
                priorities.add(new ContextPriority("episodic_memory", 1.0));
                priorities.add(new ContextPriority("working_memory", 0.6));
                priorities.add(new ContextPriority("semantic_memory", 0.5));
                break;
            default:
                priorities.add(new ContextPriority("working_memory", 0.8));
                priorities.add(new ContextPriority("semantic_memory", 0.7));
                priorities.add(new ContextPriority("episodic_memory", 0.6));
        }
        
        return priorities;
    }
    
    private CompressionStrategy determineCompressionStrategy(RoutingStrategy strategy, MemoryState memoryState) {
        if (memoryState.getTokenUtilization() > 0.9) {
            return CompressionStrategy.AGGRESSIVE;
        } else if (memoryState.getTokenUtilization() > 0.7) {
            return CompressionStrategy.MODERATE;
        } else {
            return CompressionStrategy.MINIMAL;
        }
    }
    
    private double calculateDecisionConfidence(RoutingStrategy strategy, QueryAnalysis queryAnalysis, MemoryState memoryState) {
        // 基于多个因素计算决策置信度
        double complexityConfidence = queryAnalysis.getComplexity() > complexityThreshold ? 0.8 : 0.9;
        double memoryConfidence = memoryState.getTokenUtilization() < 0.8 ? 0.9 : 0.7;
        
        return (complexityConfidence + memoryConfidence) / 2.0;
    }
    
    // ========== 枚举和内部类 ==========
    
    public enum QueryType {
        FACTUAL, PROCEDURAL, ANALYTICAL, CREATIVE, CONVERSATIONAL
    }
    
    public enum RoutingStrategy {
        WORKING_MEMORY_FOCUSED,
        SEMANTIC_FOCUSED,
        EPISODIC_FOCUSED,
        COMPREHENSIVE,
        BALANCED,
        HIERARCHICAL_COMPRESSION,
        SELECTIVE_RETENTION,
        CONTEXT_RESET
    }
    
    public enum ShiftType {
        NONE, MINOR, MODERATE, MAJOR
    }
    
    public enum CompressionStrategy {
        MINIMAL, MODERATE, AGGRESSIVE
    }
    
    /**
     * 查询分析结果
     */
    public static class QueryAnalysis {
        private final double complexity;
        private final QueryType queryType;
        private final List<String> keyConcepts;
        private final List<String> intents;
        
        public QueryAnalysis(double complexity, QueryType queryType, 
                           List<String> keyConcepts, List<String> intents) {
            this.complexity = complexity;
            this.queryType = queryType;
            this.keyConcepts = new ArrayList<>(keyConcepts);
            this.intents = new ArrayList<>(intents);
        }
        
        // Getters
        public double getComplexity() { return complexity; }
        public QueryType getQueryType() { return queryType; }
        public List<String> getKeyConcepts() { return new ArrayList<>(keyConcepts); }
        public List<String> getIntents() { return new ArrayList<>(intents); }
    }
    
    /**
     * 记忆状态
     */
    public static class MemoryState {
        private final int workingMemoryTokens;
        private final int semanticMemoryTokens;
        private final int episodicMemoryTokens;
        private final double tokenUtilization;
        private final double workingMemoryQuality;
        private final double semanticMemoryQuality;
        private final double episodicMemoryQuality;
        
        public MemoryState(int workingMemoryTokens, int semanticMemoryTokens, int episodicMemoryTokens,
                          double tokenUtilization, double workingMemoryQuality, 
                          double semanticMemoryQuality, double episodicMemoryQuality) {
            this.workingMemoryTokens = workingMemoryTokens;
            this.semanticMemoryTokens = semanticMemoryTokens;
            this.episodicMemoryTokens = episodicMemoryTokens;
            this.tokenUtilization = tokenUtilization;
            this.workingMemoryQuality = workingMemoryQuality;
            this.semanticMemoryQuality = semanticMemoryQuality;
            this.episodicMemoryQuality = episodicMemoryQuality;
        }
        
        // Getters
        public int getWorkingMemoryTokens() { return workingMemoryTokens; }
        public int getSemanticMemoryTokens() { return semanticMemoryTokens; }
        public int getEpisodicMemoryTokens() { return episodicMemoryTokens; }
        public double getTokenUtilization() { return tokenUtilization; }
        public double getWorkingMemoryQuality() { return workingMemoryQuality; }
        public double getSemanticMemoryQuality() { return semanticMemoryQuality; }
        public double getEpisodicMemoryQuality() { return episodicMemoryQuality; }
    }
    
    /**
     * 话题转换分析
     */
    public static class TopicShiftAnalysis {
        private final ShiftType shiftType;
        private final double shiftIntensity;
        private final List<String> previousTopics;
        private final List<String> currentTopics;
        
        public TopicShiftAnalysis(ShiftType shiftType, double shiftIntensity,
                                 List<String> previousTopics, List<String> currentTopics) {
            this.shiftType = shiftType;
            this.shiftIntensity = shiftIntensity;
            this.previousTopics = new ArrayList<>(previousTopics);
            this.currentTopics = new ArrayList<>(currentTopics);
        }
        
        // Getters
        public ShiftType getShiftType() { return shiftType; }
        public double getShiftIntensity() { return shiftIntensity; }
        public List<String> getPreviousTopics() { return new ArrayList<>(previousTopics); }
        public List<String> getCurrentTopics() { return new ArrayList<>(currentTopics); }
    }
    
    /**
     * Token分配
     */
    public static class TokenAllocation {
        private final int workingMemoryTokens;
        private final int semanticMemoryTokens;
        private final int episodicMemoryTokens;
        
        public TokenAllocation(int workingMemoryTokens, int semanticMemoryTokens, int episodicMemoryTokens) {
            this.workingMemoryTokens = workingMemoryTokens;
            this.semanticMemoryTokens = semanticMemoryTokens;
            this.episodicMemoryTokens = episodicMemoryTokens;
        }
        
        // Getters
        public int getWorkingMemoryTokens() { return workingMemoryTokens; }
        public int getSemanticMemoryTokens() { return semanticMemoryTokens; }
        public int getEpisodicMemoryTokens() { return episodicMemoryTokens; }
        public int getTotalTokens() { return workingMemoryTokens + semanticMemoryTokens + episodicMemoryTokens; }
    }
    
    /**
     * 上下文优先级
     */
    public static class ContextPriority {
        private final String contextType;
        private final double priority;
        
        public ContextPriority(String contextType, double priority) {
            this.contextType = contextType;
            this.priority = priority;
        }
        
        // Getters
        public String getContextType() { return contextType; }
        public double getPriority() { return priority; }
    }
    
    /**
     * 路由决策
     */
    public static class RoutingDecision {
        private final RoutingStrategy strategy;
        private final TokenAllocation tokenAllocation;
        private final List<ContextPriority> priorities;
        private final CompressionStrategy compressionStrategy;
        private final double confidence;
        private final LocalDateTime timestamp;
        
        public RoutingDecision(RoutingStrategy strategy, TokenAllocation tokenAllocation,
                              List<ContextPriority> priorities, CompressionStrategy compressionStrategy,
                              double confidence, LocalDateTime timestamp) {
            this.strategy = strategy;
            this.tokenAllocation = tokenAllocation;
            this.priorities = new ArrayList<>(priorities);
            this.compressionStrategy = compressionStrategy;
            this.confidence = confidence;
            this.timestamp = timestamp;
        }
        
        // Getters
        public RoutingStrategy getStrategy() { return strategy; }
        public TokenAllocation getTokenAllocation() { return tokenAllocation; }
        public int getTokenBudget() { return tokenAllocation.getTotalTokens(); }
        public List<ContextPriority> getPriorities() { return new ArrayList<>(priorities); }
        public CompressionStrategy getCompressionStrategy() { return compressionStrategy; }
        public double getConfidence() { return confidence; }
        public LocalDateTime getTimestamp() { return timestamp; }
    }
}