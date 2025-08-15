package cn.hehouhui.example.rag.retrieval;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.rag.Query;
import org.springframework.ai.rag.retrieval.search.DocumentRetriever;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.Filter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.CacheManager;
import org.springframework.cache.Cache;
import org.springframework.data.redis.core.ReactiveRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Mono;

import jakarta.annotation.PostConstruct;
import java.time.LocalDateTime;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.Collectors;

/**
 * 多源检索器
 * 支持从多个向量存储和数据源检索文档，并进行结果合并和排序
 * 实现 Spring AI 的 DocumentRetriever 接口以适配 RAG 流水线
 * 
 * @author HeHui
 * @date 2025-08-15
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MultiRetrieverDocumentRetriever implements DocumentRetriever {

    private final List<VectorStore> vectorStores;

    /**
     * 文档压缩器
     */
    private final DocumentCompressor documentCompressor;
    
    /**
     * Spring缓存管理器
     */
    private final CacheManager cacheManager;
    
    /**
     * Redis响应式模板，用于存储统计信息
     */
    private final ReactiveRedisTemplate<String, Object> reactiveRedisTemplate;

    @Value("${rag.retrieval.multi-retriever.enabled:true}")
    private boolean enabled;

    @Value("${rag.retrieval.multi-retriever.parallel-search.enabled:true}")
    private boolean parallelSearchEnabled;

    @Value("${rag.retrieval.multi-retriever.timeout-ms:10000}")
    private long timeoutMs;

    @Value("${rag.retrieval.multi-retriever.max-results-per-store:10}")
    private int maxResultsPerStore;

    @Value("${rag.retrieval.multi-retriever.total-max-results:50}")
    private int totalMaxResults;

    @Value("${rag.retrieval.multi-retriever.similarity-threshold:0.7}")
    private double similarityThreshold;

    @Value("${rag.retrieval.multi-retriever.deduplication.enabled:true}")
    private boolean deduplicationEnabled;

    @Value("${rag.retrieval.multi-retriever.deduplication.similarity-threshold:0.95}")
    private double deduplicationSimilarityThreshold;

    @Value("${rag.retrieval.multi-retriever.result-fusion.enabled:true}")
    private boolean resultFusionEnabled;

    @Value("${rag.retrieval.multi-retriever.result-fusion.strategy:RRF}")
    private String resultFusionStrategy; // RRF (Reciprocal Rank Fusion), CombSUM, CombMNZ

    @Value("${rag.retrieval.multi-retriever.fallback.enabled:true}")
    private boolean fallbackEnabled;

    @Value("${rag.retrieval.multi-retriever.cache.enabled:true}")
    private boolean cacheEnabled;

    @Value("${rag.retrieval.multi-retriever.cache.ttl-minutes:30}")
    private int cacheTtlMinutes;

    // 线程池
    private ExecutorService executorService;
    
    // 缓存实例
    private Cache vectorSearchCache;
    
    // 统计信息键前缀
    private static final String STATS_KEY_PREFIX = "rag:retriever:stats:";
    private static final String GLOBAL_STATS_KEY = "rag:retriever:stats:global";
    
    // 缓存相关常量
    private static final String CACHE_NAME = "vectorSearch";
    private static final Duration STATS_CACHE_TTL = Duration.ofHours(24);
    
    // 本地统计信息（用于快速访问）
    private final Map<String, RetrieverStats> retrieverStats = new ConcurrentHashMap<>();
    private final GlobalStats globalStats = new GlobalStats();
    

    @PostConstruct
    public void initialize() {
        if (!enabled) {
            log.info("多源检索器已禁用");
            return;
        }

        // 初始化线程池
        if (parallelSearchEnabled) {
            // 创建虚拟线程池 核心线程为 核心数 * 2048
            int coreCount = Runtime.getRuntime().availableProcessors() * 2048 * vectorStores.size();
            executorService = Executors.newFixedThreadPool(
                coreCount,
                // 线程命名：便于日志追踪
                Thread.ofVirtual().name("vector-", 0).factory()
            );
        }

        // 初始化缓存
        vectorSearchCache = cacheManager.getCache(CACHE_NAME);
        if (vectorSearchCache == null) {
            log.warn("未找到{}缓存配置，将禁用缓存功能", CACHE_NAME);
            cacheEnabled = false;
        }
        
        // 初始化统计信息
        for (int i = 0; i < vectorStores.size(); i++) {
            String storeId = "store_" + i;
            retrieverStats.put(storeId, new RetrieverStats(storeId));
            // 从Redis加载历史统计信息
            loadStatsFromRedis(storeId).subscribe();
        }
        
        // 加载全局统计信息
        loadGlobalStatsFromRedis().subscribe();

        log.info("多源检索器初始化完成，共配置{}个向量存储", vectorStores.size());
    }

    /**
     * Spring AI DocumentRetriever接口实现
     */
    @Override
    public List<Document> retrieve(Query query) {
        if (!enabled) {
            log.debug("多源检索器已禁用，返回空结果");
            return Collections.emptyList();
        }

        String queryText = query.text();
        if (!StringUtils.hasText(queryText)) {
            log.warn("查询文本为空，返回空结果");
            return Collections.emptyList();
        }

        // 构建检索选项
        RetrievalOptions options = RetrievalOptions.builder()
                .maxResults(totalMaxResults)
                .similarityThreshold(similarityThreshold)
                .compressionEnabled(false)
                .build();

        return retrieve(queryText, options);
    }

    /**
     * 检索文档（扩展方法）
     */
    public List<Document> retrieve(String query, RetrievalOptions options) {
        if (!enabled) {
            log.debug("多源检索器已禁用，返回空结果");
            return Collections.emptyList();
        }

        if (!StringUtils.hasText(query)) {
            log.warn("查询文本为空，返回空结果");
            return Collections.emptyList();
        }

        long startTime = System.currentTimeMillis();
        String cacheKey = buildCacheKey(query, options);
        
        try {
            // 检查缓存
            if (cacheEnabled && vectorSearchCache != null) {
                @SuppressWarnings("unchecked")
                List<Document> cachedResult = vectorSearchCache.get(cacheKey, List.class);
                if (cachedResult != null) {
                    log.debug("从缓存返回检索结果: query={}, results={}", query, cachedResult.size());
                    globalStats.recordCacheHit();
                    saveGlobalStatsToRedis().subscribe(); // 异步保存统计信息
                    return new ArrayList<>(cachedResult);
                }
            }

            globalStats.recordCacheMiss();
            
            // 执行多源检索
            List<Document> results = performMultiRetrieval(query, options);
            
            // 缓存结果
            if (cacheEnabled && vectorSearchCache != null && !results.isEmpty()) {
                vectorSearchCache.put(cacheKey, results);
            }
            
            long executionTime = System.currentTimeMillis() - startTime;
            globalStats.recordRetrieval(executionTime, results.size());
            
            // 异步保存统计信息到Redis
            saveGlobalStatsToRedis().subscribe();
            
            log.debug("多源检索完成: query={}, results={}, time={}ms", 
                    query, results.size(), executionTime);
            
            return results;
            
        } catch (Exception e) {
            long executionTime = System.currentTimeMillis() - startTime;
            globalStats.recordError(executionTime);
            
            // 异步保存统计信息到Redis
            saveGlobalStatsToRedis().subscribe();
            
            log.error("多源检索失败: query={}, error={}", query, e.getMessage(), e);
            
            // 降级处理
            if (fallbackEnabled && !vectorStores.isEmpty()) {
                return performFallbackRetrieval(query, options);
            }
            
            return Collections.emptyList();
        }
    }

    /**
     * 执行多源检索
     */
    private List<Document> performMultiRetrieval(String query, RetrievalOptions options) {
        if (vectorStores.isEmpty()) {
            log.warn("没有配置向量存储，返回空结果");
            return Collections.emptyList();
        }

        List<Document> allResults;

        if (parallelSearchEnabled && vectorStores.size() > 1) {
            // 并行检索
            allResults = performParallelRetrieval(query, options);
        } else {
            // 串行检索
            allResults = performSequentialRetrieval(query, options);
        }

        // 后处理
        return postProcessResults(allResults, options);
    }

    /**
     * 并行检索
     */
    private List<Document> performParallelRetrieval(String query, RetrievalOptions options) {
        List<Future<List<Document>>> futures = new ArrayList<>();
        
        for (int i = 0; i < vectorStores.size(); i++) {
            VectorStore store = vectorStores.get(i);
            String storeId = "store_" + i;
            
            Future<List<Document>> future = executorService.submit(() -> {
                return retrieveFromStore(store, storeId, query, options);
            });
            
            futures.add(future);
        }

        List<Document> allResults = new ArrayList<>();
        
        for (Future<List<Document>> future : futures) {
            try {
                List<Document> results = future.get(timeoutMs, TimeUnit.MILLISECONDS);
                if (results != null) {
                    allResults.addAll(results);
                }
            } catch (TimeoutException e) {
                log.warn("向量存储检索超时");
                future.cancel(true);
            } catch (Exception e) {
                log.warn("向量存储检索异常: {}", e.getMessage());
            }
        }
        
        return allResults;
    }

    /**
     * 串行检索
     */
    private List<Document> performSequentialRetrieval(String query, RetrievalOptions options) {
        List<Document> allResults = new ArrayList<>();
        
        for (int i = 0; i < vectorStores.size(); i++) {
            VectorStore store = vectorStores.get(i);
            String storeId = "store_" + i;
            
            try {
                List<Document> results = retrieveFromStore(store, storeId, query, options);
                if (results != null) {
                    allResults.addAll(results);
                }
            } catch (Exception e) {
                log.warn("向量存储{}检索失败: {}", storeId, e.getMessage());
            }
        }
        
        return allResults;
    }

    /**
     * 从单个向量存储检索
     */
    private List<Document> retrieveFromStore(VectorStore store, String storeId, 
                                           String query, RetrievalOptions options) {
        long startTime = System.currentTimeMillis();
        RetrieverStats stats = retrieverStats.get(storeId);
        
        try {
            SearchRequest.Builder builder = SearchRequest.builder()
                    .query(query)
                    .topK(options.getMaxResults())
                    .similarityThreshold(options.getSimilarityThreshold());
            
            // 暂时移除filter相关代码，因为API变化较大
            // TODO: 适配新版本的Filter API
            
            SearchRequest searchRequest = builder.build();
            
            List<Document> results = store.similaritySearch(searchRequest);
            
            long executionTime = System.currentTimeMillis() - startTime;
            stats.recordSuccess(executionTime, results.size());
            
            // 异步保存统计信息到Redis
            saveStatsToRedis(storeId).subscribe();
            
            log.debug("从{}检索到{}个文档，耗时{}ms", storeId, results.size(), executionTime);
            
            return results;
            
        } catch (Exception e) {
            long executionTime = System.currentTimeMillis() - startTime;
            stats.recordError(executionTime);
            
            // 异步保存统计信息到Redis
            saveStatsToRedis(storeId).subscribe();
            
            log.error("从{}检索失败: {}", storeId, e.getMessage(), e);
            return Collections.emptyList();
        }
    }

    /**
     * 后处理结果
     */
    private List<Document> postProcessResults(List<Document> documents, RetrievalOptions options) {
        if (documents.isEmpty()) {
            return documents;
        }

        List<Document> processedResults = new ArrayList<>(documents);

        // 去重
        if (deduplicationEnabled) {
            processedResults = deduplicateDocuments(processedResults);
        }

        // 结果融合
        if (resultFusionEnabled && vectorStores.size() > 1) {
            processedResults = fuseResults(processedResults);
        }

        // 排序和截取
        processedResults = processedResults.stream()
                .sorted((d1, d2) -> {
                    Double score1 = getDocumentScore(d1);
                    Double score2 = getDocumentScore(d2);
                    return Double.compare(score2, score1); // 降序
                })
                .limit(options.getMaxResults())
                .collect(Collectors.toList());

        // 压缩（如果启用）
        if (options.isCompressionEnabled() && documentCompressor != null) {
            processedResults = documentCompressor.compress(processedResults, options.getCompressionRatio());
        }

        return processedResults;
    }

    /**
     * 文档去重
     */
    private List<Document> deduplicateDocuments(List<Document> documents) {
        Map<String, Document> uniqueDocuments = new LinkedHashMap<>();
        
        for (Document doc : documents) {
            String content = doc.getText();
            if (content == null || content.trim().isEmpty()) {
                continue;
            }
            
            boolean isDuplicate = false;
            for (String existingContent : uniqueDocuments.keySet()) {
                if (calculateSimilarity(content, existingContent) > deduplicationSimilarityThreshold) {
                    isDuplicate = true;
                    break;
                }
            }
            
            if (!isDuplicate) {
                uniqueDocuments.put(content, doc);
            }
        }
        
        return new ArrayList<>(uniqueDocuments.values());
    }

    /**
     * 结果融合
     */
    private List<Document> fuseResults(List<Document> documents) {
        switch (resultFusionStrategy.toUpperCase()) {
            case "RRF":
                return reciprocalRankFusion(documents);
            case "COMBSUM":
                return combSum(documents);
            case "COMBMNZ":
                return combMnz(documents);
            default:
                log.warn("未知的结果融合策略: {}, 使用默认RRF", resultFusionStrategy);
                return reciprocalRankFusion(documents);
        }
    }

    /**
     * 倒数排名融合 (Reciprocal Rank Fusion)
     */
    private List<Document> reciprocalRankFusion(List<Document> documents) {
        Map<String, Double> scoreMap = new HashMap<>();
        Map<String, Document> docMap = new HashMap<>();
        
        for (int i = 0; i < documents.size(); i++) {
            Document doc = documents.get(i);
            String content = doc.getText();
            
            if (content != null) {
                double rrfScore = 1.0 / (i + 60); // RRF公式: 1/(rank + k), k=60
                scoreMap.merge(content, rrfScore, Double::sum);
                docMap.put(content, doc);
            }
        }
        
        return scoreMap.entrySet().stream()
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                .map(entry -> {
                    Document doc = docMap.get(entry.getKey());
                    // 更新文档分数
                    Map<String, Object> metadata = new HashMap<>(doc.getMetadata());
                    metadata.put("fusion_score", entry.getValue());
                    return new Document(doc.getText(), metadata);
                })
                .collect(Collectors.toList());
    }

    /**
     * CombSUM融合
     */
    private List<Document> combSum(List<Document> documents) {
        Map<String, Double> scoreMap = new HashMap<>();
        Map<String, Document> docMap = new HashMap<>();
        
        for (Document doc : documents) {
            String content = doc.getText();
            if (content != null) {
                Double score = getDocumentScore(doc);
                scoreMap.merge(content, score, Double::sum);
                docMap.put(content, doc);
            }
        }
        
        return scoreMap.entrySet().stream()
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                .map(entry -> {
                    Document doc = docMap.get(entry.getKey());
                    Map<String, Object> metadata = new HashMap<>(doc.getMetadata());
                    metadata.put("fusion_score", entry.getValue());
                    return new Document(doc.getText(), metadata);
                })
                .collect(Collectors.toList());
    }

    /**
     * CombMNZ融合
     */
    private List<Document> combMnz(List<Document> documents) {
        Map<String, Double> scoreMap = new HashMap<>();
        Map<String, Integer> countMap = new HashMap<>();
        Map<String, Document> docMap = new HashMap<>();
        
        for (Document doc : documents) {
            String content = doc.getText();
            if (content != null) {
                Double score = getDocumentScore(doc);
                scoreMap.merge(content, score, Double::sum);
                countMap.merge(content, 1, Integer::sum);
                docMap.put(content, doc);
            }
        }
        
        return scoreMap.entrySet().stream()
                .sorted((e1, e2) -> {
                    double score1 = e1.getValue() * countMap.get(e1.getKey());
                    double score2 = e2.getValue() * countMap.get(e2.getKey());
                    return Double.compare(score2, score1);
                })
                .map(entry -> {
                    Document doc = docMap.get(entry.getKey());
                    double fusionScore = entry.getValue() * countMap.get(entry.getKey());
                    Map<String, Object> metadata = new HashMap<>(doc.getMetadata());
                    metadata.put("fusion_score", fusionScore);
                    return new Document(doc.getText(), metadata);
                })
                .collect(Collectors.toList());
    }

    /**
     * 降级检索
     */
    private List<Document> performFallbackRetrieval(String query, RetrievalOptions options) {
        log.info("执行降级检索: query={}", query);
        
        try {
            // 使用第一个可用的向量存储进行简单检索
            VectorStore fallbackStore = vectorStores.get(0);
            SearchRequest searchRequest = SearchRequest.builder()
                    .query(query)
                    .topK(Math.min(maxResultsPerStore, options.getMaxResults()))
                    .similarityThreshold(Math.max(0.5, options.getSimilarityThreshold() - 0.1))
                    .build();
            
            List<Document> results = fallbackStore.similaritySearch(searchRequest);
            
            log.info("降级检索完成: results={}", results.size());
            return results;
            
        } catch (Exception e) {
            log.error("降级检索也失败了: {}", e.getMessage(), e);
            return Collections.emptyList();
        }
    }

    /**
     * 获取文档分数
     */
    private Double getDocumentScore(Document document) {
        Object score = document.getMetadata().get("distance");
        if (score instanceof Number) {
            return 1.0 - ((Number) score).doubleValue(); // 距离转换为相似度
        }
        
        score = document.getMetadata().get("score");
        if (score instanceof Number) {
            return ((Number) score).doubleValue();
        }
        
        return 0.0;
    }

    /**
     * 计算文本相似度（简单实现）
     */
    private double calculateSimilarity(String text1, String text2) {
        if (text1 == null || text2 == null) {
            return 0.0;
        }
        
        if (text1.equals(text2)) {
            return 1.0;
        }
        
        // 简单的Jaccard相似度
        Set<String> words1 = new HashSet<>(Arrays.asList(text1.toLowerCase().split("\\s+")));
        Set<String> words2 = new HashSet<>(Arrays.asList(text2.toLowerCase().split("\\s+")));
        
        Set<String> intersection = new HashSet<>(words1);
        intersection.retainAll(words2);
        
        Set<String> union = new HashSet<>(words1);
        union.addAll(words2);
        
        return union.isEmpty() ? 0.0 : (double) intersection.size() / union.size();
    }

    /**
     * 构建缓存键
     */
    private String buildCacheKey(String query, RetrievalOptions options) {
        return String.format("%s_%d_%.2f_%s", 
                query.hashCode(), 
                options.getMaxResults(), 
                options.getSimilarityThreshold(),
                options.getFilter() != null ? options.getFilter().hashCode() : "null");
    }

    /**
     * 清理过期缓存
     */
    public void cleanupExpiredCache() {
        if (!cacheEnabled || vectorSearchCache == null) {
            return;
        }
        
        // Spring Cache Manager会自动处理过期，这里只需要记录日志
        log.debug("缓存清理由CacheManager自动处理");
    }

    /**
     * 获取统计信息
     */
    public Map<String, Object> getStats() {
        Map<String, Object> stats = new HashMap<>();
        stats.put("global", globalStats.toMap());
        stats.put("retrievers", retrieverStats.entrySet().stream()
                .collect(Collectors.toMap(
                        Map.Entry::getKey,
                        entry -> entry.getValue().toMap()
                )));
        stats.put("cacheEnabled", cacheEnabled);
        stats.put("cacheTtlMinutes", cacheTtlMinutes);
        stats.put("cacheType", "Spring CacheManager");
        return stats;
    }

    /**
     * 检索选项
     */
    public static class RetrievalOptions {
        private int maxResults = 50;
        private double similarityThreshold = 0.7;
        private boolean compressionEnabled = false;
        private double compressionRatio = 0.8;
        private Filter filter;

        public static RetrievalOptions builder() {
            return new RetrievalOptions();
        }

        public RetrievalOptions maxResults(int maxResults) {
            this.maxResults = maxResults;
            return this;
        }

        public RetrievalOptions similarityThreshold(double threshold) {
            this.similarityThreshold = threshold;
            return this;
        }

        public RetrievalOptions compressionEnabled(boolean enabled) {
            this.compressionEnabled = enabled;
            return this;
        }

        public RetrievalOptions compressionRatio(double ratio) {
            this.compressionRatio = ratio;
            return this;
        }

        public RetrievalOptions filter(Filter filter) {
            this.filter = filter;
            return this;
        }

        public RetrievalOptions build() {
            return this;
        }

        // Getters
        public int getMaxResults() { return maxResults; }
        public double getSimilarityThreshold() { return similarityThreshold; }
        public boolean isCompressionEnabled() { return compressionEnabled; }
        public double getCompressionRatio() { return compressionRatio; }
        public Filter getFilter() { return filter; }
    }

    /**
     * 从Redis加载统计信息
     */
    private Mono<Void> loadStatsFromRedis(String storeId) {
        String key = STATS_KEY_PREFIX + storeId;
        return reactiveRedisTemplate.opsForHash().entries(key)
                .collectMap(entry -> entry.getKey().toString(), Map.Entry::getValue)
                .doOnNext(data -> {
                    if (!data.isEmpty()) {
                        RetrieverStats stats = retrieverStats.get(storeId);
                        // 从Redis数据恢复统计信息
                        // 这里可以根据需要实现具体的恢复逻辑
                        log.debug("从Redis加载{}的统计信息", storeId);
                    }
                })
                .then();
    }

    /**
     * 保存统计信息到Redis
     */
    private Mono<Void> saveStatsToRedis(String storeId) {
        String key = STATS_KEY_PREFIX + storeId;
        RetrieverStats stats = retrieverStats.get(storeId);
        if (stats != null) {
            return reactiveRedisTemplate.opsForHash().putAll(key, stats.toMap())
                    .then(reactiveRedisTemplate.expire(key, STATS_CACHE_TTL))
                    .then();
        }
        return Mono.empty();
    }

    /**
     * 从Redis加载全局统计信息
     */
    private Mono<Void> loadGlobalStatsFromRedis() {
        return reactiveRedisTemplate.opsForHash().entries(GLOBAL_STATS_KEY)
                .collectMap(entry -> entry.getKey().toString(), Map.Entry::getValue)
                .doOnNext(data -> {
                    if (!data.isEmpty()) {
                        // 从Redis数据恢复全局统计信息
                        log.debug("从Redis加载全局统计信息");
                    }
                })
                .then();
    }

    /**
     * 保存全局统计信息到Redis
     */
    private Mono<Void> saveGlobalStatsToRedis() {
        return reactiveRedisTemplate.opsForHash().putAll(GLOBAL_STATS_KEY, globalStats.toMap())
                .then(reactiveRedisTemplate.expire(GLOBAL_STATS_KEY, STATS_CACHE_TTL))
                .then();
    }

    /**
     * 检索器统计信息
     */
    private static class RetrieverStats {
        private final String name;
        private long totalRequests = 0;
        private long successfulRequests = 0;
        private long failedRequests = 0;
        private long totalExecutionTime = 0;
        private long totalDocuments = 0;
        private double averageExecutionTime = 0.0;
        private double successRate = 0.0;

        public RetrieverStats(String name) {
            this.name = name;
        }

        public synchronized void recordSuccess(long executionTime, int documentCount) {
            totalRequests++;
            successfulRequests++;
            totalExecutionTime += executionTime;
            totalDocuments += documentCount;
            updateAverages();
        }

        public synchronized void recordError(long executionTime) {
            totalRequests++;
            failedRequests++;
            totalExecutionTime += executionTime;
            updateAverages();
        }

        private void updateAverages() {
            averageExecutionTime = totalRequests > 0 ? (double) totalExecutionTime / totalRequests : 0.0;
            successRate = totalRequests > 0 ? (double) successfulRequests / totalRequests : 0.0;
        }

        public Map<String, Object> toMap() {
            Map<String, Object> map = new HashMap<>();
            map.put("name", name);
            map.put("total_requests", totalRequests);
            map.put("successful_requests", successfulRequests);
            map.put("failed_requests", failedRequests);
            map.put("total_execution_time", totalExecutionTime);
            map.put("total_documents", totalDocuments);
            map.put("average_execution_time", averageExecutionTime);
            map.put("success_rate", successRate);
            return map;
        }
    }

    /**
     * 全局统计信息
     */
    private static class GlobalStats {
        private long totalRetrievals = 0;
        private long successfulRetrievals = 0;
        private long failedRetrievals = 0;
        private long totalExecutionTime = 0;
        private long totalDocuments = 0;
        private long cacheHits = 0;
        private long cacheMisses = 0;
        private double averageExecutionTime = 0.0;
        private double successRate = 0.0;
        private double cacheHitRate = 0.0;

        public synchronized void recordRetrieval(long executionTime, int documentCount) {
            totalRetrievals++;
            successfulRetrievals++;
            totalExecutionTime += executionTime;
            totalDocuments += documentCount;
            updateAverages();
        }

        public synchronized void recordError(long executionTime) {
            totalRetrievals++;
            failedRetrievals++;
            totalExecutionTime += executionTime;
            updateAverages();
        }

        public synchronized void recordCacheHit() {
            cacheHits++;
            updateAverages();
        }

        public synchronized void recordCacheMiss() {
            cacheMisses++;
            updateAverages();
        }

        private void updateAverages() {
            averageExecutionTime = totalRetrievals > 0 ? (double) totalExecutionTime / totalRetrievals : 0.0;
            successRate = totalRetrievals > 0 ? (double) successfulRetrievals / totalRetrievals : 0.0;
            long totalCacheRequests = cacheHits + cacheMisses;
            cacheHitRate = totalCacheRequests > 0 ? (double) cacheHits / totalCacheRequests : 0.0;
        }

        public Map<String, Object> toMap() {
            Map<String, Object> map = new HashMap<>();
            map.put("total_retrievals", totalRetrievals);
            map.put("successful_retrievals", successfulRetrievals);
            map.put("failed_retrievals", failedRetrievals);
            map.put("total_execution_time", totalExecutionTime);
            map.put("total_documents", totalDocuments);
            map.put("cache_hits", cacheHits);
            map.put("cache_misses", cacheMisses);
            map.put("average_execution_time", averageExecutionTime);
            map.put("success_rate", successRate);
            map.put("cache_hit_rate", cacheHitRate);
            return map;
        }
    }
}
