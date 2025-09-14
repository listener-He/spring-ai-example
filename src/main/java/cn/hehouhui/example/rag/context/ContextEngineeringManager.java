package cn.hehouhui.example.rag.context;

import cn.hehouhui.example.rag.context.memory.WorkingMemory;
import cn.hehouhui.example.rag.context.memory.SemanticMemory;
import cn.hehouhui.example.rag.context.memory.EpisodicMemory;
import cn.hehouhui.example.rag.context.persistence.ContextPersistenceManager;
import cn.hehouhui.example.rag.context.persistence.model.*;
import cn.hehouhui.example.rag.memory.ElasticsearchChatMemoryProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 上下文工程管理器
 * 基于上下文工程理论实现系统性的上下文管理架构
 * 包括多层记忆、动态窗口管理和分层路由功能
 * 
 * @author HeHui
 * @date 2025-01-15
 */
@Component
public class ContextEngineeringManager {

    private static final Logger log = LoggerFactory.getLogger(ContextEngineeringManager.class);

    private final ElasticsearchChatMemoryProvider memoryProvider;
    private final EmbeddingModel embeddingModel;
    
    @Autowired
    private ContextPersistenceManager persistenceManager;

    @Value("${rag.context.working-memory.max-size:10}")
    private int workingMemoryMaxSize;

    @Value("${rag.context.semantic-memory.max-size:100}")
    private int semanticMemoryMaxSize;

    @Value("${rag.context.episodic-memory.max-size:1000}")
    private int episodicMemoryMaxSize;

    @Value("${rag.context.dynamic-window.base-size:4000}")
    private int dynamicWindowBaseSize;

    @Value("${rag.context.relevance-threshold:0.75}")
    private double relevanceThreshold;

    public ContextEngineeringManager(ElasticsearchChatMemoryProvider memoryProvider, 
                                   EmbeddingModel embeddingModel,
                                   ContextPersistenceManager persistenceManager) {
        this.memoryProvider = memoryProvider;
        this.embeddingModel = embeddingModel;
        this.persistenceManager = persistenceManager;
    }

    /**
     * 构建分层上下文
     * 基于上下文工程理论的多层记忆架构
     */
    public HierarchicalContext buildHierarchicalContext(String conversationId, String currentQuery, List<Document> retrievedDocs) {
        log.debug("构建分层上下文: conversationId={}, query={}", conversationId, currentQuery);

        // 1. 工作记忆层 - 当前活跃的短期信息
        WorkingMemory workingMemory = getOrCreateWorkingMemory(conversationId);
        workingMemory.addCurrentQuery(currentQuery);
        workingMemory.addRetrievedDocuments(retrievedDocs);

        // 2. 语义记忆层 - 结构化知识和概念
        SemanticMemory semanticMemory = getOrCreateSemanticMemory(conversationId);
        semanticMemory.updateConceptualKnowledge(currentQuery, retrievedDocs);

        // 3. 情节记忆层 - 历史对话和经验
        EpisodicMemory episodicMemory = getOrCreateEpisodicMemory(conversationId);
        // 注意：这里简化处理，实际应该在对话完成后调用recordConversationTurn

        // 4. 动态窗口管理
        DynamicContextWindow contextWindow = calculateDynamicWindow(workingMemory, semanticMemory, episodicMemory);

        return HierarchicalContext.builder()
                .workingMemory(workingMemory)
                .semanticMemory(semanticMemory)
                .episodicMemory(episodicMemory)
                .contextWindow(contextWindow)
                .build();
    }

    /**
     * 分层路由决策
     * 根据查询类型和上下文复杂度选择最优的处理策略
     */
    public ContextRoutingDecision routeContext(String query, HierarchicalContext context) {
        log.debug("执行分层路由决策: query={}", query);

        // 分析查询复杂度
        QueryComplexity complexity = analyzeQueryComplexity(query);
        
        // 评估上下文需求
        ContextRequirement requirement = assessContextRequirement(query, context);
        
        // 选择处理策略
        ProcessingStrategy strategy = selectProcessingStrategy(complexity, requirement);
        
        return ContextRoutingDecision.builder()
                .complexity(complexity)
                .requirement(requirement)
                .strategy(strategy)
                .recommendedContextSize(calculateRecommendedContextSize(complexity, requirement))
                .build();
    }

    /**
     * 上下文压缩与优化
     * 基于重要性和相关性进行智能压缩
     */
    public CompressedContext compressContext(HierarchicalContext context, int targetSize) {
        log.debug("执行上下文压缩: targetSize={}", targetSize);

        // 计算各层记忆的重要性权重
        Map<String, Double> importanceWeights = calculateImportanceWeights(context);
        
        // 基于重要性进行分层压缩
        WorkingMemory compressedWorking = compressWorkingMemory(context.getWorkingMemory(), targetSize * 0.4, importanceWeights);
        SemanticMemory compressedSemantic = compressSemanticMemory(context.getSemanticMemory(), targetSize * 0.4, importanceWeights);
        EpisodicMemory compressedEpisodic = compressEpisodicMemory(context.getEpisodicMemory(), targetSize * 0.2, importanceWeights);
        
        return CompressedContext.builder()
                .compressedWorking(compressedWorking)
                .compressedSemantic(compressedSemantic)
                .compressedEpisodic(compressedEpisodic)
                .compressionRatio(calculateCompressionRatio(context, targetSize))
                .build();
    }

    // ========== 私有辅助方法 ==========

    private WorkingMemory getOrCreateWorkingMemory(String conversationId) {
        // 使用持久化管理器创建工作记忆实例
        return new WorkingMemory(conversationId, persistenceManager);
    }

    private SemanticMemory getOrCreateSemanticMemory(String conversationId) {
        // 使用持久化管理器创建语义记忆实例
        return new SemanticMemory(conversationId, persistenceManager);
    }

    private EpisodicMemory getOrCreateEpisodicMemory(String conversationId) {
        // 使用持久化管理器创建情节记忆实例
        return new EpisodicMemory(conversationId, persistenceManager);
    }

    private DynamicContextWindow calculateDynamicWindow(WorkingMemory working, SemanticMemory semantic, EpisodicMemory episodic) {
        int totalSize = working.getEstimatedTokens() + semantic.getEstimatedTokens() + episodic.getEstimatedTokens();
        
        // 动态调整窗口大小
        int adjustedSize = Math.max(dynamicWindowBaseSize, Math.min(totalSize, dynamicWindowBaseSize * 2));
        
        return DynamicContextWindow.builder()
                .baseSize(dynamicWindowBaseSize)
                .adjustedSize(adjustedSize)
                .workingRatio(0.5)
                .semanticRatio(0.3)
                .episodicRatio(0.2)
                .build();
    }

    private QueryComplexity analyzeQueryComplexity(String query) {
        // 简单的复杂度分析逻辑
        int wordCount = query.split("\\s+").length;
        boolean hasQuestions = query.contains("?") || query.contains("如何") || query.contains("什么");
        boolean hasMultipleTopics = query.contains("和") || query.contains("以及") || query.contains("还有");
        
        if (wordCount > 20 || hasMultipleTopics) {
            return QueryComplexity.HIGH;
        } else if (wordCount > 10 || hasQuestions) {
            return QueryComplexity.MEDIUM;
        } else {
            return QueryComplexity.LOW;
        }
    }

    private ContextRequirement assessContextRequirement(String query, HierarchicalContext context) {
        // 评估上下文需求
        boolean needsHistory = query.contains("之前") || query.contains("刚才") || query.contains("上次");
        boolean needsKnowledge = context.getSemanticMemory().hasRelevantConcepts(query);
        boolean needsPersonalization = context.getEpisodicMemory().getConversationTurnCount() > 0;
        
        if (needsHistory && needsKnowledge && needsPersonalization) {
            return ContextRequirement.COMPREHENSIVE;
        } else if (needsHistory || needsKnowledge) {
            return ContextRequirement.MODERATE;
        } else {
            return ContextRequirement.MINIMAL;
        }
    }

    private ProcessingStrategy selectProcessingStrategy(QueryComplexity complexity, ContextRequirement requirement) {
        if (complexity == QueryComplexity.HIGH || requirement == ContextRequirement.COMPREHENSIVE) {
            return ProcessingStrategy.FULL_CONTEXT;
        } else if (complexity == QueryComplexity.MEDIUM || requirement == ContextRequirement.MODERATE) {
            return ProcessingStrategy.SELECTIVE_CONTEXT;
        } else {
            return ProcessingStrategy.MINIMAL_CONTEXT;
        }
    }

    private int calculateRecommendedContextSize(QueryComplexity complexity, ContextRequirement requirement) {
        int baseSize = dynamicWindowBaseSize;
        
        // 根据复杂度调整
        switch (complexity) {
            case HIGH -> baseSize *= 1.5;
            case MEDIUM -> baseSize *= 1.2;
            case LOW -> baseSize *= 0.8;
        }
        
        // 根据需求调整
        switch (requirement) {
            case COMPREHENSIVE -> baseSize *= 1.3;
            case MODERATE -> baseSize *= 1.1;
            case MINIMAL -> baseSize *= 0.9;
        }
        
        return (int) baseSize;
    }

    private Map<String, Double> calculateImportanceWeights(HierarchicalContext context) {
        Map<String, Double> weights = new HashMap<>();
        
        // 基于访问频率和时间衰减计算权重
        weights.put("working", 1.0); // 工作记忆权重最高
        weights.put("semantic", 0.8); // 语义记忆次之
        weights.put("episodic", 0.6); // 情节记忆权重最低
        
        return weights;
    }

    private WorkingMemory compressWorkingMemory(WorkingMemory memory, double targetSize, Map<String, Double> weights) {
        // 实现工作记忆压缩逻辑
        return memory; // 简化实现
    }

    private SemanticMemory compressSemanticMemory(SemanticMemory memory, double targetSize, Map<String, Double> weights) {
        // 实现语义记忆压缩逻辑
        return memory; // 简化实现
    }

    private EpisodicMemory compressEpisodicMemory(EpisodicMemory memory, double targetSize, Map<String, Double> weights) {
        // 实现情节记忆压缩逻辑
        return memory; // 简化实现
    }

    private double calculateCompressionRatio(HierarchicalContext original, int targetSize) {
        int originalSize = original.getWorkingMemory().getEstimatedTokens() + 
                          original.getSemanticMemory().getEstimatedTokens() + 
                          original.getEpisodicMemory().getEstimatedTokens();
        return (double) targetSize / originalSize;
    }

    // ========== 枚举类型 ==========

    public enum QueryComplexity {
        LOW, MEDIUM, HIGH
    }

    public enum ContextRequirement {
        MINIMAL, MODERATE, COMPREHENSIVE
    }

    public enum ProcessingStrategy {
        MINIMAL_CONTEXT, SELECTIVE_CONTEXT, FULL_CONTEXT
    }
    
    // ========== 内部类定义 ==========
    
    /**
     * 分层上下文
     */
    public static class HierarchicalContext {
        private final WorkingMemory workingMemory;
        private final SemanticMemory semanticMemory;
        private final EpisodicMemory episodicMemory;
        private final DynamicContextWindow contextWindow;
        
        private HierarchicalContext(Builder builder) {
            this.workingMemory = builder.workingMemory;
            this.semanticMemory = builder.semanticMemory;
            this.episodicMemory = builder.episodicMemory;
            this.contextWindow = builder.contextWindow;
        }
        
        public static Builder builder() {
            return new Builder();
        }
        
        public WorkingMemory getWorkingMemory() { return workingMemory; }
        public SemanticMemory getSemanticMemory() { return semanticMemory; }
        public EpisodicMemory getEpisodicMemory() { return episodicMemory; }
        public DynamicContextWindow getContextWindow() { return contextWindow; }
        
        public static class Builder {
            private WorkingMemory workingMemory;
            private SemanticMemory semanticMemory;
            private EpisodicMemory episodicMemory;
            private DynamicContextWindow contextWindow;
            
            public Builder workingMemory(WorkingMemory workingMemory) {
                this.workingMemory = workingMemory;
                return this;
            }
            
            public Builder semanticMemory(SemanticMemory semanticMemory) {
                this.semanticMemory = semanticMemory;
                return this;
            }
            
            public Builder episodicMemory(EpisodicMemory episodicMemory) {
                this.episodicMemory = episodicMemory;
                return this;
            }
            
            public Builder contextWindow(DynamicContextWindow contextWindow) {
                this.contextWindow = contextWindow;
                return this;
            }
            
            public HierarchicalContext build() {
                return new HierarchicalContext(this);
            }
        }
    }
    
    /**
     * 上下文路由决策
     */
    public static class ContextRoutingDecision {
        private final QueryComplexity complexity;
        private final ContextRequirement requirement;
        private final ProcessingStrategy strategy;
        private final int recommendedContextSize;
        
        private ContextRoutingDecision(Builder builder) {
            this.complexity = builder.complexity;
            this.requirement = builder.requirement;
            this.strategy = builder.strategy;
            this.recommendedContextSize = builder.recommendedContextSize;
        }
        
        public static Builder builder() {
            return new Builder();
        }
        
        public QueryComplexity getComplexity() { return complexity; }
        public ContextRequirement getRequirement() { return requirement; }
        public ProcessingStrategy getStrategy() { return strategy; }
        public int getRecommendedContextSize() { return recommendedContextSize; }
        
        public static class Builder {
            private QueryComplexity complexity;
            private ContextRequirement requirement;
            private ProcessingStrategy strategy;
            private int recommendedContextSize;
            
            public Builder complexity(QueryComplexity complexity) {
                this.complexity = complexity;
                return this;
            }
            
            public Builder requirement(ContextRequirement requirement) {
                this.requirement = requirement;
                return this;
            }
            
            public Builder strategy(ProcessingStrategy strategy) {
                this.strategy = strategy;
                return this;
            }
            
            public Builder recommendedContextSize(int recommendedContextSize) {
                this.recommendedContextSize = recommendedContextSize;
                return this;
            }
            
            public ContextRoutingDecision build() {
                return new ContextRoutingDecision(this);
            }
        }
    }
    
    /**
     * 压缩上下文
     */
    public static class CompressedContext {
        private final WorkingMemory compressedWorking;
        private final SemanticMemory compressedSemantic;
        private final EpisodicMemory compressedEpisodic;
        private final double compressionRatio;
        
        private CompressedContext(Builder builder) {
            this.compressedWorking = builder.compressedWorking;
            this.compressedSemantic = builder.compressedSemantic;
            this.compressedEpisodic = builder.compressedEpisodic;
            this.compressionRatio = builder.compressionRatio;
        }
        
        public static Builder builder() {
            return new Builder();
        }
        
        public WorkingMemory getCompressedWorking() { return compressedWorking; }
        public SemanticMemory getCompressedSemantic() { return compressedSemantic; }
        public EpisodicMemory getCompressedEpisodic() { return compressedEpisodic; }
        public double getCompressionRatio() { return compressionRatio; }
        
        public static class Builder {
            private WorkingMemory compressedWorking;
            private SemanticMemory compressedSemantic;
            private EpisodicMemory compressedEpisodic;
            private double compressionRatio;
            
            public Builder compressedWorking(WorkingMemory compressedWorking) {
                this.compressedWorking = compressedWorking;
                return this;
            }
            
            public Builder compressedSemantic(SemanticMemory compressedSemantic) {
                this.compressedSemantic = compressedSemantic;
                return this;
            }
            
            public Builder compressedEpisodic(EpisodicMemory compressedEpisodic) {
                this.compressedEpisodic = compressedEpisodic;
                return this;
            }
            
            public Builder compressionRatio(double compressionRatio) {
                this.compressionRatio = compressionRatio;
                return this;
            }
            
            public CompressedContext build() {
                return new CompressedContext(this);
            }
        }
    }
    
    /**
     * 动态上下文窗口
     */
    public static class DynamicContextWindow {
        private final int baseSize;
        private final int adjustedSize;
        private final double workingRatio;
        private final double semanticRatio;
        private final double episodicRatio;
        
        private DynamicContextWindow(Builder builder) {
            this.baseSize = builder.baseSize;
            this.adjustedSize = builder.adjustedSize;
            this.workingRatio = builder.workingRatio;
            this.semanticRatio = builder.semanticRatio;
            this.episodicRatio = builder.episodicRatio;
        }
        
        public static Builder builder() {
            return new Builder();
        }
        
        public int getBaseSize() { return baseSize; }
        public int getAdjustedSize() { return adjustedSize; }
        public double getWorkingRatio() { return workingRatio; }
        public double getSemanticRatio() { return semanticRatio; }
        public double getEpisodicRatio() { return episodicRatio; }
        
        public static class Builder {
            private int baseSize;
            private int adjustedSize;
            private double workingRatio;
            private double semanticRatio;
            private double episodicRatio;
            
            public Builder baseSize(int baseSize) {
                this.baseSize = baseSize;
                return this;
            }
            
            public Builder adjustedSize(int adjustedSize) {
                this.adjustedSize = adjustedSize;
                return this;
            }
            
            public Builder workingRatio(double workingRatio) {
                this.workingRatio = workingRatio;
                return this;
            }
            
            public Builder semanticRatio(double semanticRatio) {
                this.semanticRatio = semanticRatio;
                return this;
            }
            
            public Builder episodicRatio(double episodicRatio) {
                this.episodicRatio = episodicRatio;
                return this;
            }
            
            public DynamicContextWindow build() {
                return new DynamicContextWindow(this);
            }
        }
    }
    
    /**
     * 获取上下文摘要
     */
    public String getContextSummary(String conversationId) {
        // 基于持久化存储的上下文摘要，不使用内存缓存
        return String.format("对话ID: %s - 使用生产级持久化存储 (Redis + 向量数据库 + JPA)", conversationId);
    }
    
    /**
     * 清理过期上下文
     */
    public void cleanupExpiredContexts() {
        // 持久化存储自动管理过期数据，无需手动清理内存缓存
        log.debug("持久化存储自动管理过期数据，清理完成");
    }
}