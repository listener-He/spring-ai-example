package cn.hehouhui.example.rag.retrieval;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.*;
import java.util.stream.Collectors;

/**
 * 文档压缩器
 * 对检索到的文档进行压缩处理，减少token消耗，提高RAG效率
 * 支持多种压缩策略：摘要提取、关键句选择、内容截断等
 * 
 * @author HeHui
 * @date 2025-08-15
 */
@Component
public class DocumentCompressor {

    private static final Logger log = LoggerFactory.getLogger(DocumentCompressor.class);


    @Value("${rag.retrieval.compression.enabled:true}")
    private boolean enabled;

    @Value("${rag.retrieval.compression.strategy:EXTRACTIVE}")
    private String compressionStrategy; // EXTRACTIVE, ABSTRACTIVE, TRUNCATE, HYBRID

    @Value("${rag.retrieval.compression.max-tokens-per-document:500}")
    private int maxTokensPerDocument;

    @Value("${rag.retrieval.compression.min-sentence-length:20}")
    private int minSentenceLength;

    @Value("${rag.retrieval.compression.max-sentence-length:200}")
    private int maxSentenceLength;

    @Value("${rag.retrieval.compression.key-sentence-ratio:0.3}")
    private double keySentenceRatio;

    @Value("${rag.retrieval.compression.similarity-threshold:0.8}")
    private double similarityThreshold;

    @Value("${rag.retrieval.compression.preserve-metadata:true}")
    private boolean preserveMetadata;

    @Value("${rag.retrieval.compression.remove-duplicates:true}")
    private boolean removeDuplicates;

    /**
     * 压缩文档列表
     * 
     * @param documents 原始文档列表
     * @param compressionRatio 压缩比例 (0.0-1.0)
     * @return 压缩后的文档列表
     */
    public List<Document> compress(List<Document> documents, double compressionRatio) {
        if (!enabled || documents == null || documents.isEmpty()) {
            return documents != null ? documents : Collections.emptyList();
        }

        if (compressionRatio <= 0.0 || compressionRatio >= 1.0) {
            log.warn("无效的压缩比例: {}, 使用默认值0.7", compressionRatio);
            compressionRatio = 0.7;
        }

        log.debug("开始文档压缩: documents={}, ratio={}, strategy={}", 
                documents.size(), compressionRatio, compressionStrategy);

        try {
            List<Document> compressedDocuments = performCompression(documents, compressionRatio);
            
            log.debug("文档压缩完成: original={}, compressed={}", 
                    documents.size(), compressedDocuments.size());
            
            return compressedDocuments;
            
        } catch (Exception e) {
            log.error("文档压缩失败: {}", e.getMessage(), e);
            return documents; // 失败时返回原始文档
        }
    }

    /**
     * 执行压缩
     */
    private List<Document> performCompression(List<Document> documents, double compressionRatio) {
        switch (compressionStrategy.toUpperCase()) {
            case "EXTRACTIVE":
                return extractiveCompression(documents, compressionRatio);
            case "ABSTRACTIVE":
                return abstractiveCompression(documents, compressionRatio);
            case "TRUNCATE":
                return truncateCompression(documents, compressionRatio);
            case "HYBRID":
                return hybridCompression(documents, compressionRatio);
            default:
                log.warn("未知的压缩策略: {}, 使用默认EXTRACTIVE", compressionStrategy);
                return extractiveCompression(documents, compressionRatio);
        }
    }

    /**
     * 抽取式压缩
     * 选择最重要的句子保留
     */
    private List<Document> extractiveCompression(List<Document> documents, double compressionRatio) {
        List<Document> compressedDocuments = new ArrayList<>();
        
        for (Document doc : documents) {
            String content = doc.getText();
            if (!StringUtils.hasText(content)) {
                continue;
            }
            
            // 分句
            List<String> sentences = splitIntoSentences(content);
            if (sentences.isEmpty()) {
                continue;
            }
            
            // 计算每个句子的重要性分数
            Map<String, Double> sentenceScores = calculateSentenceScores(sentences, content);
            
            // 选择重要句子，结合keySentenceRatio配置
            int targetSentenceCount = Math.max(1, (int) (sentences.size() * compressionRatio * keySentenceRatio));
            List<String> selectedSentences = sentenceScores.entrySet().stream()
                    .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                    .limit(targetSentenceCount)
                    .map(Map.Entry::getKey)
                    .collect(Collectors.toList());
            
            // 按原始顺序重新排列
            List<String> orderedSentences = sentences.stream()
                    .filter(selectedSentences::contains)
                    .collect(Collectors.toList());
            
            String compressedContent = String.join(" ", orderedSentences);
            
            // 检查token限制
            if (estimateTokenCount(compressedContent) > maxTokensPerDocument) {
                compressedContent = truncateToTokenLimit(compressedContent, maxTokensPerDocument);
            }
            
            // 创建压缩后的文档
            Document compressedDoc = createCompressedDocument(doc, compressedContent, "extractive");
            compressedDocuments.add(compressedDoc);
        }
        
        return removeDuplicates ? removeDuplicateDocuments(compressedDocuments) : compressedDocuments;
    }

    /**
     * 摘要式压缩
     * 生成文档摘要（简化实现）
     */
    private List<Document> abstractiveCompression(List<Document> documents, double compressionRatio) {
        List<Document> compressedDocuments = new ArrayList<>();
        
        for (Document doc : documents) {
            String content = doc.getText();
            if (!StringUtils.hasText(content)) {
                continue;
            }
            
            // 简化的摘要生成：选择关键句子并重新组织
            List<String> sentences = splitIntoSentences(content);
            if (sentences.isEmpty()) {
                continue;
            }
            
            Map<String, Double> sentenceScores = calculateSentenceScores(sentences, content);
            
            int targetSentenceCount = Math.max(1, (int) (sentences.size() * compressionRatio * keySentenceRatio));
            List<String> keySentences = sentenceScores.entrySet().stream()
                    .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                    .limit(targetSentenceCount)
                    .map(Map.Entry::getKey)
                    .collect(Collectors.toList());
            
            // 生成摘要（简化版本）
            String summary = generateSummary(keySentences, content);
            
            // 检查token限制
            if (estimateTokenCount(summary) > maxTokensPerDocument) {
                summary = truncateToTokenLimit(summary, maxTokensPerDocument);
            }
            
            Document compressedDoc = createCompressedDocument(doc, summary, "abstractive");
            compressedDocuments.add(compressedDoc);
        }
        
        return removeDuplicates ? removeDuplicateDocuments(compressedDocuments) : compressedDocuments;
    }

    /**
     * 截断式压缩
     * 简单截断到指定长度
     */
    private List<Document> truncateCompression(List<Document> documents, double compressionRatio) {
        List<Document> compressedDocuments = new ArrayList<>();
        
        for (Document doc : documents) {
            String content = doc.getText();
            if (!StringUtils.hasText(content)) {
                continue;
            }
            
            int targetLength = (int) (content.length() * compressionRatio);
            String truncatedContent = content.length() > targetLength ? 
                    content.substring(0, targetLength) + "..." : content;
            
            Document compressedDoc = createCompressedDocument(doc, truncatedContent, "truncate");
            compressedDocuments.add(compressedDoc);
        }
        
        return removeDuplicates ? removeDuplicateDocuments(compressedDocuments) : compressedDocuments;
    }

    /**
     * 混合压缩
     * 结合多种压缩策略
     */
    private List<Document> hybridCompression(List<Document> documents, double compressionRatio) {
        List<Document> compressedDocuments = new ArrayList<>();
        
        for (Document doc : documents) {
            String content = doc.getText();
            if (!StringUtils.hasText(content)) {
                continue;
            }
            
            // 先进行抽取式压缩
            List<String> sentences = splitIntoSentences(content);
            if (sentences.isEmpty()) {
                continue;
            }
            
            Map<String, Double> sentenceScores = calculateSentenceScores(sentences, content);
            
            // 选择重要句子（比单纯抽取式更激进）
            int targetSentenceCount = Math.max(1, (int) (sentences.size() * compressionRatio * 0.8));
            List<String> selectedSentences = sentenceScores.entrySet().stream()
                    .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                    .limit(targetSentenceCount)
                    .map(Map.Entry::getKey)
                    .collect(Collectors.toList());
            
            String extractedContent = String.join(" ", selectedSentences);
            
            // 再进行长度截断
            int maxLength = (int) (content.length() * compressionRatio);
            String finalContent = extractedContent.length() > maxLength ?
                    extractedContent.substring(0, maxLength) + "..." : extractedContent;
            
            Document compressedDoc = createCompressedDocument(doc, finalContent, "hybrid");
            compressedDocuments.add(compressedDoc);
        }
        
        return removeDuplicates ? removeDuplicateDocuments(compressedDocuments) : compressedDocuments;
    }

    /**
     * 分句
     */
    private List<String> splitIntoSentences(String text) {
        if (!StringUtils.hasText(text)) {
            return Collections.emptyList();
        }
        
        // 简单的分句规则
        String[] sentences = text.split("[.!?。！？]+");
        
        return Arrays.stream(sentences)
                .map(String::trim)
                .filter(s -> s.length() >= minSentenceLength && s.length() <= maxSentenceLength)
                .collect(Collectors.toList());
    }

    /**
     * 计算句子重要性分数（使用多维度评分）
     */
    private Map<String, Double> calculateSentenceScores(List<String> sentences, String fullText) {
        Map<String, Double> scores = new HashMap<>();
        
        // 计算词频
        Map<String, Integer> wordFreq = calculateWordFrequency(fullText);
        
        // 计算句子嵌入向量（简化版本）
        Map<String, double[]> sentenceEmbeddings = calculateSentenceEmbeddings(sentences);
        
        // 计算查询相关性（如果有查询上下文）
        String queryContext = extractQueryContext(fullText);
        
        for (String sentence : sentences) {
            double tfIdfScore = calculateSentenceScore(sentence, wordFreq);
            double positionScore = calculatePositionScore(sentence, sentences);
            double lengthScore = calculateLengthScore(sentence);
            double semanticScore = calculateSemanticScore(sentence, sentenceEmbeddings, queryContext);
            double diversityScore = calculateDiversityScore(sentence, sentences, sentenceEmbeddings);
            
            // 综合评分
            double finalScore = 0.3 * tfIdfScore + 0.2 * positionScore + 0.1 * lengthScore + 
                              0.25 * semanticScore + 0.15 * diversityScore;
            
            scores.put(sentence, finalScore);
        }
        
        return scores;
    }

    /**
     * 计算单个句子的TF-IDF分数
     */
    private double calculateSentenceScore(String sentence, Map<String, Integer> wordFreq) {
        if (!StringUtils.hasText(sentence)) {
            return 0.0;
        }
        
        String[] words = sentence.toLowerCase().split("\\s+");
        double totalScore = 0.0;
        int validWords = 0;
        
        for (String word : words) {
            word = word.replaceAll("[^a-zA-Z0-9\u4e00-\u9fa5]", "");
            if (word.length() > 1) {
                Integer freq = wordFreq.get(word);
                if (freq != null) {
                    // TF-IDF计算：TF * log(总词数/词频)
                    double tf = (double) freq / wordFreq.values().stream().mapToInt(Integer::intValue).sum();
                    double idf = Math.log((double) wordFreq.size() / freq);
                    totalScore += tf * idf;
                    validWords++;
                }
            }
        }
        
        return validWords > 0 ? totalScore / validWords : 0.0;
    }

    /**
     * 计算词频
     */
    private Map<String, Integer> calculateWordFrequency(String text) {
        Map<String, Integer> wordFreq = new HashMap<>();
        
        if (!StringUtils.hasText(text)) {
            return wordFreq;
        }
        
        String[] words = text.toLowerCase().split("\\s+");
        
        for (String word : words) {
            word = word.replaceAll("[^a-zA-Z0-9\u4e00-\u9fa5]", "");
            if (word.length() > 1) {
                wordFreq.merge(word, 1, Integer::sum);
            }
        }
        
        return wordFreq;
    }

    /**
     * 生成摘要（简化实现）
     */
    private String generateSummary(List<String> keySentences, String originalContent) {
        if (keySentences.isEmpty()) {
            return "";
        }
        
        // 简单的摘要生成：连接关键句子
        StringBuilder summary = new StringBuilder();
        
        for (int i = 0; i < keySentences.size(); i++) {
            String sentence = keySentences.get(i).trim();
            if (!sentence.isEmpty()) {
                if (i > 0) {
                    summary.append(" ");
                }
                summary.append(sentence);
                if (!sentence.endsWith(".") && !sentence.endsWith("。")) {
                    summary.append(".");
                }
            }
        }
        
        return summary.toString();
    }

    /**
     * 创建压缩后的文档
     */
    private Document createCompressedDocument(Document originalDoc, String compressedContent, String method) {
        Map<String, Object> metadata = preserveMetadata ? 
                new HashMap<>(originalDoc.getMetadata()) : new HashMap<>();
        
        // 添加压缩相关的元数据
        metadata.put("compression_method", method);
        metadata.put("original_length", originalDoc.getText().length());
        metadata.put("compressed_length", compressedContent.length());
        metadata.put("compression_ratio", 
                (double) compressedContent.length() / originalDoc.getText().length());
        metadata.put("compressed_at", System.currentTimeMillis());
        
        return new Document(compressedContent, metadata);
    }

    /**
     * 移除重复文档
     */
    private List<Document> removeDuplicateDocuments(List<Document> documents) {
        Map<String, Document> uniqueDocuments = new LinkedHashMap<>();
        
        for (Document doc : documents) {
            String content = doc.getText();
            if (StringUtils.hasText(content)) {
                boolean isDuplicate = false;
                
                for (String existingContent : uniqueDocuments.keySet()) {
                    if (calculateContentSimilarity(content, existingContent) > similarityThreshold) {
                        isDuplicate = true;
                        break;
                    }
                }
                
                if (!isDuplicate) {
                    uniqueDocuments.put(content, doc);
                }
            }
        }
        
        return new ArrayList<>(uniqueDocuments.values());
    }

    /**
     * 计算内容相似度（使用嵌入向量）
     */
    private double calculateContentSimilarity(String content1, String content2) {
        if (content1 == null || content2 == null) {
            return 0.0;
        }
        
        if (content1.equals(content2)) {
            return 1.0;
        }
        
        // 使用嵌入向量计算语义相似度
        double[] embedding1 = calculateTextEmbedding(content1);
        double[] embedding2 = calculateTextEmbedding(content2);
        
        double semanticSimilarity = calculateCosineSimilarity(embedding1, embedding2);
        
        // 结合Jaccard相似度作为补充
        Set<String> words1 = new HashSet<>(Arrays.asList(content1.toLowerCase().split("\\s+")));
        Set<String> words2 = new HashSet<>(Arrays.asList(content2.toLowerCase().split("\\s+")));
        
        Set<String> intersection = new HashSet<>(words1);
        intersection.retainAll(words2);
        
        Set<String> union = new HashSet<>(words1);
        union.addAll(words2);
        
        double jaccardSimilarity = union.isEmpty() ? 0.0 : (double) intersection.size() / union.size();
        
        // 综合语义相似度和词汇相似度
        return 0.7 * semanticSimilarity + 0.3 * jaccardSimilarity;
    }

    /**
     * 根据token限制截断文本
     */
    private String truncateToTokenLimit(String text, int maxTokens) {
        if (!StringUtils.hasText(text)) {
            return text;
        }
        
        int currentTokens = estimateTokenCount(text);
        if (currentTokens <= maxTokens) {
            return text;
        }
        
        // 按比例截断
        double ratio = (double) maxTokens / currentTokens;
        int targetLength = (int) (text.length() * ratio);
        
        if (targetLength >= text.length()) {
            return text;
        }
        
        // 在句子边界截断
        String truncated = text.substring(0, targetLength);
        int lastSentenceEnd = Math.max(
            Math.max(truncated.lastIndexOf('.'), truncated.lastIndexOf('。')),
            Math.max(truncated.lastIndexOf('!'), truncated.lastIndexOf('！'))
        );
        
        if (lastSentenceEnd > 0 && lastSentenceEnd > targetLength * 0.7) {
            return truncated.substring(0, lastSentenceEnd + 1);
        }
        
        return truncated + "...";
    }
    
    /**
     * 估算token数量（简化实现）
     */
    private int estimateTokenCount(String text) {
        if (!StringUtils.hasText(text)) {
            return 0;
        }
        
        // 简单估算：中文字符按1个token，英文单词按1个token
        int chineseChars = 0;
        int englishWords = 0;
        
        for (char c : text.toCharArray()) {
            if (c >= 0x4e00 && c <= 0x9fa5) { // 中文字符范围
                chineseChars++;
            }
        }
        
        String[] words = text.replaceAll("[\u4e00-\u9fa5]", "").split("\\s+");
        englishWords = (int) Arrays.stream(words)
                .filter(word -> word.length() > 0)
                .count();
        
        return chineseChars + englishWords;
    }

    /**
     * 获取压缩统计信息
     */
    public Map<String, Object> getCompressionStats(List<Document> originalDocs, List<Document> compressedDocs) {
        Map<String, Object> stats = new HashMap<>();
        
        if (originalDocs == null || compressedDocs == null) {
            return stats;
        }
        
        int originalCount = originalDocs.size();
        int compressedCount = compressedDocs.size();
        
        int originalTotalLength = originalDocs.stream()
                .mapToInt(doc -> doc.getText().length())
                .sum();
        
        int compressedTotalLength = compressedDocs.stream()
                .mapToInt(doc -> doc.getText().length())
                .sum();
        
        stats.put("original_document_count", originalCount);
        stats.put("compressed_document_count", compressedCount);
        stats.put("document_reduction_ratio", 
                originalCount > 0 ? (double) compressedCount / originalCount : 0.0);
        stats.put("original_total_length", originalTotalLength);
        stats.put("compressed_total_length", compressedTotalLength);
        stats.put("content_compression_ratio", 
                originalTotalLength > 0 ? (double) compressedTotalLength / originalTotalLength : 0.0);
        stats.put("compression_strategy", compressionStrategy);
        stats.put("enabled", enabled);
        
        return stats;
    }

    /**
     * 计算句子嵌入向量（简化版本）
     */
    private Map<String, double[]> calculateSentenceEmbeddings(List<String> sentences) {
        Map<String, double[]> embeddings = new HashMap<>();
        
        for (String sentence : sentences) {
            double[] embedding = calculateTextEmbedding(sentence);
            embeddings.put(sentence, embedding);
        }
        
        return embeddings;
    }

    /**
     * 计算文本嵌入向量（简化实现）
     */
    private double[] calculateTextEmbedding(String text) {
        if (!StringUtils.hasText(text)) {
            return new double[100]; // 返回零向量
        }
        
        // 简化的词袋模型嵌入
        String[] words = text.toLowerCase().split("\\s+");
        double[] embedding = new double[100];
        
        for (String word : words) {
            word = word.replaceAll("[^a-zA-Z0-9\u4e00-\u9fa5]", "");
            if (word.length() > 1) {
                int hash = Math.abs(word.hashCode()) % 100;
                embedding[hash] += 1.0;
            }
        }
        
        // 归一化
        double norm = 0.0;
        for (double value : embedding) {
            norm += value * value;
        }
        norm = Math.sqrt(norm);
        
        if (norm > 0) {
            for (int i = 0; i < embedding.length; i++) {
                embedding[i] /= norm;
            }
        }
        
        return embedding;
    }

    /**
     * 计算余弦相似度
     */
    private double calculateCosineSimilarity(double[] vector1, double[] vector2) {
        if (vector1.length != vector2.length) {
            return 0.0;
        }
        
        double dotProduct = 0.0;
        double norm1 = 0.0;
        double norm2 = 0.0;
        
        for (int i = 0; i < vector1.length; i++) {
            dotProduct += vector1[i] * vector2[i];
            norm1 += vector1[i] * vector1[i];
            norm2 += vector2[i] * vector2[i];
        }
        
        if (norm1 == 0.0 || norm2 == 0.0) {
            return 0.0;
        }
        
        return dotProduct / (Math.sqrt(norm1) * Math.sqrt(norm2));
    }

    /**
     * 提取查询上下文
     */
    private String extractQueryContext(String fullText) {
        // 简化实现：提取前100个字符作为上下文
        return fullText.length() > 100 ? fullText.substring(0, 100) : fullText;
    }

    /**
     * 计算位置分数
     */
    private double calculatePositionScore(String sentence, List<String> sentences) {
        int index = sentences.indexOf(sentence);
        int total = sentences.size();
        
        // 开头和结尾的句子更重要
        if (index == 0 || index == total - 1) {
            return 1.0;
        } else if (index < total * 0.2 || index > total * 0.8) {
            return 0.8;
        } else {
            return 0.5;
        }
    }

    /**
     * 计算长度分数
     */
    private double calculateLengthScore(String sentence) {
        int length = sentence.length();
        
        // 适中长度的句子得分更高
        if (length >= 50 && length <= 150) {
            return 1.0;
        } else if (length >= 30 && length <= 200) {
            return 0.8;
        } else {
            return 0.5;
        }
    }

    /**
     * 计算语义分数
     */
    private double calculateSemanticScore(String sentence, Map<String, double[]> sentenceEmbeddings, String queryContext) {
        double[] sentenceEmbedding = sentenceEmbeddings.get(sentence);
        double[] queryEmbedding = calculateTextEmbedding(queryContext);
        
        return calculateCosineSimilarity(sentenceEmbedding, queryEmbedding);
    }

    /**
     * 计算多样性分数
     */
    private double calculateDiversityScore(String sentence, List<String> sentences, Map<String, double[]> sentenceEmbeddings) {
        double[] sentenceEmbedding = sentenceEmbeddings.get(sentence);
        double maxSimilarity = 0.0;
        
        for (String otherSentence : sentences) {
            if (!sentence.equals(otherSentence)) {
                double[] otherEmbedding = sentenceEmbeddings.get(otherSentence);
                double similarity = calculateCosineSimilarity(sentenceEmbedding, otherEmbedding);
                maxSimilarity = Math.max(maxSimilarity, similarity);
            }
        }
        
        // 与其他句子相似度越低，多样性分数越高
        return 1.0 - maxSimilarity;
    }
}