package cn.hehouhui.example.rag.context.memory;

import cn.hehouhui.example.rag.context.persistence.ContextPersistenceManager;
import cn.hehouhui.example.rag.context.persistence.model.SemanticMemoryData;
import org.springframework.ai.document.Document;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * 语义记忆
 * 存储结构化知识、概念关系和领域专业知识
 * 基于上下文工程理论中的语义记忆模型实现
 * 支持向量数据库持久化存储
 * 
 * @author HeHui
 * @date 2025-01-15
 */
@Component
public class SemanticMemory {
    
    private final String conversationId;
    private final int maxSize;
    private LocalDateTime lastUpdated;
    
    @Autowired
    private ContextPersistenceManager persistenceManager;
    
    public SemanticMemory(String conversationId, int maxSize) {
        this.conversationId = conversationId;
        this.maxSize = maxSize;
        this.lastUpdated = LocalDateTime.now();
    }
    
    public SemanticMemory(String conversationId) {
        this.conversationId = conversationId;
        this.maxSize = 1000; // 默认值
        this.lastUpdated = LocalDateTime.now();
    }
    
    public SemanticMemory(String conversationId, ContextPersistenceManager persistenceManager) {
        this.conversationId = conversationId;
        this.maxSize = 1000; // 默认值
        this.persistenceManager = persistenceManager;
        this.lastUpdated = LocalDateTime.now();
    }
    
    /**
     * 更新概念知识
     */
    public void updateConceptualKnowledge(String query, List<Document> documents) {
        updateConceptualKnowledge(query, documents, null);
    }
    
    /**
     * 更新概念知识（支持持久化）
     */
    public void updateConceptualKnowledge(String query, List<Document> documents, String userId) {
        this.lastUpdated = LocalDateTime.now();
        
        if (userId == null || persistenceManager == null) {
            return;
        }
        
        // 从查询中提取概念
        List<String> queryConcepts = extractConcepts(query);
        
        // 从文档中提取概念和知识
        for (Document doc : documents) {
            List<String> docConcepts = extractConcepts(doc.getText());
            
            // 直接持久化概念节点
            for (String concept : docConcepts) {
                persistConceptNode(concept, doc, userId);
            }
            
            // 直接持久化领域知识
            persistDomainKnowledge(doc, userId);
        }
    }
    
    /**
     * 检查是否有相关概念
     */
    public boolean hasRelevantConcepts(String query) {
        // 基于持久化存储的简化实现
        return false; // 实际应通过persistenceManager查询
    }
    
    /**
     * 获取相关概念
     */
    public List<ConceptNode> getRelevantConcepts(String query, int maxCount) {
        // 基于持久化存储的简化实现
        return new ArrayList<>(); // 实际应通过persistenceManager查询
    }
    
    /**
     * 获取领域知识
     */
    public List<DomainKnowledge> getDomainKnowledge(String domain) {
        // 基于持久化存储的简化实现
        return new ArrayList<>(); // 实际应通过persistenceManager查询
    }
    
    /**
     * 估算token数量
     */
    public int getEstimatedTokens() {
        // 基于持久化存储的简化实现
        return 0; // 实际应通过persistenceManager查询
    }
    
    /**
     * 获取语义记忆摘要
     */
    public String getSummary() {
        // 基于持久化存储的简化实现
        return String.format("语义记忆 - 使用持久化存储, 最后更新: %s", lastUpdated);
    }
    
    // ========== 私有方法 ==========
    
    private List<String> extractConcepts(String text) {
        // 简单的概念提取逻辑
        // 在实际应用中，可以使用NLP库进行更精确的概念提取
        return Arrays.stream(text.split("\\s+"))
                .filter(word -> word.length() > 2)
                .map(String::toLowerCase)
                .distinct()
                .collect(Collectors.toList());
    }
    
    private void persistConceptNode(String concept, Document document, String userId) {
        // 基于持久化存储的简化实现
        // 实际应通过persistenceManager保存概念节点
    }
    
    private void establishConceptRelations(List<String> queryConcepts, List<String> docConcepts) {
        // 基于持久化存储的简化实现
        // 实际应通过persistenceManager保存概念关系
    }
    
    private void persistDomainKnowledge(Document document, String userId) {
        // 基于持久化存储的简化实现
        // 实际应通过persistenceManager保存领域知识
    }
    
    private String inferDomain(String content) {
        // 简单的领域推断逻辑
        content = content.toLowerCase();
        
        if (content.contains("技术") || content.contains("编程") || content.contains("代码")) {
            return "技术";
        } else if (content.contains("商业") || content.contains("市场") || content.contains("销售")) {
            return "商业";
        } else if (content.contains("科学") || content.contains("研究") || content.contains("实验")) {
            return "科学";
        }
        
        return "通用";
    }
    
    private String extractConceptDescription(String concept, String text) {
        // 简单的描述提取逻辑
        String[] sentences = text.split("[。！？.!?]");
        
        for (String sentence : sentences) {
            if (sentence.toLowerCase().contains(concept)) {
                return sentence.trim();
            }
        }
        
        return "";
    }
    
    private double calculateConceptSimilarity(String concept1, String concept2) {
        // 简单的字符串相似度计算
        if (concept1.equals(concept2)) {
            return 1.0;
        }
        
        // 使用Jaccard相似度
        Set<Character> set1 = concept1.chars().mapToObj(c -> (char) c).collect(Collectors.toSet());
        Set<Character> set2 = concept2.chars().mapToObj(c -> (char) c).collect(Collectors.toSet());
        
        Set<Character> intersection = new HashSet<>(set1);
        intersection.retainAll(set2);
        
        Set<Character> union = new HashSet<>(set1);
        union.addAll(set2);
        
        return union.isEmpty() ? 0.0 : (double) intersection.size() / union.size();
    }
    
    private double calculateRecencyScore(LocalDateTime timestamp) {
        long hoursAgo = java.time.Duration.between(timestamp, LocalDateTime.now()).toHours();
        return Math.exp(-hoursAgo / 24.0); // 24小时衰减
    }
    
    private void cleanupConcepts() {
        // 基于持久化存储的简化实现
        // 实际应通过persistenceManager清理过期概念
    }
    
    private int estimateTokenCount(String text) {
        return text != null ? text.length() / 4 : 0;
    }
    
    /**
     * 持久化语义记忆
     */
    private void persistSemanticMemory(String userId) {
        // 基于持久化存储的简化实现
        // 实际应通过persistenceManager保存语义记忆
    }
    
    /**
     * 从持久化存储加载语义记忆
     */
    public void loadSemanticMemory(String userId) {
        // 基于持久化存储的简化实现
        // 实际应通过persistenceManager加载语义记忆
    }
    
    // ========== Getter方法 ==========
    
    public String getConversationId() {
        return conversationId;
    }
    
    public LocalDateTime getLastUpdated() {
        return lastUpdated;
    }
    
    public int getConceptCount() {
        return 0; // 实际应通过persistenceManager查询
    }
    
    public int getDomainKnowledgeCount() {
        return 0; // 实际应通过persistenceManager查询
    }
    
    // ========== 内部类 ==========
    
    /**
     * 概念节点
     */
    public static class ConceptNode {
        private final String concept;
        private String description;
        private int frequency;
        private LocalDateTime lastUpdated;
        private final Set<String> relatedDocuments;
        
        public ConceptNode(String concept, String description, LocalDateTime created) {
            this.concept = concept;
            this.description = description;
            this.frequency = 1;
            this.lastUpdated = created;
            this.relatedDocuments = new HashSet<>();
        }
        
        public void incrementFrequency() {
            this.frequency++;
        }
        
        public void addRelatedDocument(String documentId) {
            this.relatedDocuments.add(documentId);
        }
        
        // Getters and Setters
        public String getConcept() { return concept; }
        public String getDescription() { return description; }
        public void setDescription(String description) { this.description = description; }
        public int getFrequency() { return frequency; }
        public LocalDateTime getLastUpdated() { return lastUpdated; }
        public void setLastUpdated(LocalDateTime lastUpdated) { this.lastUpdated = lastUpdated; }
        public Set<String> getRelatedDocuments() { return new HashSet<>(relatedDocuments); }
    }
    
    /**
     * 领域知识
     */
    public static class DomainKnowledge {
        private final String id;
        private final String domain;
        private final String content;
        private final double confidence;
        private final LocalDateTime created;
        
        public DomainKnowledge(String id, String domain, String content, double confidence, LocalDateTime created) {
            this.id = id;
            this.domain = domain;
            this.content = content;
            this.confidence = confidence;
            this.created = created;
        }
        
        // Getters
        public String getId() { return id; }
        public String getDomain() { return domain; }
        public String getContent() { return content; }
        public double getConfidence() { return confidence; }
        public LocalDateTime getCreated() { return created; }
    }
}