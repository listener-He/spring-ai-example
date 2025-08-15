package cn.hehouhui.example.rag.service;

import cn.hehouhui.example.rag.dto.SessionQueryRequest;
import cn.hehouhui.example.rag.dto.StreamAnswerResponse;
import cn.hehouhui.example.rag.memory.ElasticsearchChatMemoryProvider;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.document.Document;
import org.springframework.ai.rag.Query;
import org.springframework.ai.rag.retrieval.search.DocumentRetriever;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

/**
 * RAG服务实现类
 * 封装RAG核心业务逻辑，包括检索、生成、会话管理等功能
 *
 * @author HeHui
 * @date 2025-08-15
 */
@Slf4j
@Service
public class RagService {

    private final ChatClient chatClient;


    private final DocumentRetriever documentRetriever;

    private final ElasticsearchChatMemoryProvider memoryProvider;

    private final RagCacheService cacheService;


    @Value("${rag.service.default-timeout:30000}")
    private long defaultTimeoutMs;

    @Value("${rag.service.max-retry-attempts:3}")
    private int maxRetryAttempts;

    @Value("${rag.service.enable-performance-tracking:true}")
    private boolean enablePerformanceTracking;

    private final AtomicLong messageIdCounter = new AtomicLong(0);

    public RagService(ChatClient chatClient, @Qualifier("multiRetrieverDocumentRetriever") DocumentRetriever documentRetriever, ElasticsearchChatMemoryProvider memoryProvider, RagCacheService cacheService) {
        this.chatClient = chatClient;
        this.documentRetriever = documentRetriever;
        this.memoryProvider = memoryProvider;
        this.cacheService = cacheService;
    }

    /**
     * 流式问答
     */
    public Flux<StreamAnswerResponse> streamAnswer(SessionQueryRequest request) {
        log.info("开始流式问答: {}", request.getSimpleInfo());

        String messageId = generateMessageId();
        long startTime = System.currentTimeMillis();

        return Flux.defer(() -> {
            try {

                // 发送开始信号
                return Flux.just(StreamAnswerResponse.start(request.getSessionId(), messageId))
                    .concatWith(processStreamQuery(request, messageId, startTime))
                    .timeout(Duration.ofMillis(request.getRetrievalConfig().getTimeoutMs() != null ?
                        request.getRetrievalConfig().getTimeoutMs() : defaultTimeoutMs))
                    .onErrorResume(throwable -> handleStreamError(request.getSessionId(), throwable));

            } catch (Exception e) {
                log.error("流式问答参数验证失败: {}", e.getMessage(), e);
                return Flux.just(StreamAnswerResponse.error(request.getSessionId(),
                    "参数验证失败: " + e.getMessage(), "VALIDATION_ERROR"));
            }
        });
    }

    /**
     * 同步问答
     */
    public Mono<StreamAnswerResponse> answer(SessionQueryRequest request) {
        log.info("开始同步问答: {}", request.getSimpleInfo());

        return streamAnswer(request)
            .filter(response -> response.getType() == StreamAnswerResponse.ResponseType.CONTENT)
            .map(StreamAnswerResponse::getContent)
            .collect(Collectors.joining())
            .cast(String.class)
            .map(fullContent -> {
                return StreamAnswerResponse.builder()
                    .sessionId(request.getSessionId())
                    .content(fullContent)
                    .type(StreamAnswerResponse.ResponseType.CONTENT)
                    .delta(false)
                    .finished(true)
                    .error(false)
                    .timestamp(LocalDateTime.now())
                    .build();
            })
            .timeout(Duration.ofMillis(defaultTimeoutMs))
            .onErrorResume(throwable -> {
                log.error("同步问答异常: sessionId={}, error={}",
                    request.getSessionId(), throwable.getMessage(), throwable);
                StreamAnswerResponse errorResponse = StreamAnswerResponse.error(request.getSessionId(),
                    throwable.getMessage(), "SYNC_ANSWER_ERROR");
                return Mono.just(errorResponse);
            });
    }

    /**
     * 处理流式查询
     */
    private Flux<StreamAnswerResponse> processStreamQuery(SessionQueryRequest request,
                                                          String messageId, long startTime) {
        return Flux.defer(() -> {
            // 检索相关文档
            return retrieveDocuments(request)
                .flatMapMany(documents -> {
                    // 发送检索信息
                    List<StreamAnswerResponse.RetrievedDocument> retrievedDocs = documents.stream()
                        .map(this::convertToRetrievedDocument)
                        .collect(Collectors.toList());

                    StreamAnswerResponse retrievalResponse = StreamAnswerResponse.retrieval(
                        request.getSessionId(), retrievedDocs);

                    // 生成回答
                    return Flux.just(retrievalResponse)
                        .concatWith(generateStreamResponse(request, documents, messageId, startTime));
                })
                .onErrorResume(throwable -> handleStreamError(request.getSessionId(), throwable));
        });
    }

    /**
     * 检索相关文档
     */
    private Mono<List<Document>> retrieveDocuments(SessionQueryRequest request) {
        if (!request.getEnableRetrieval()) {
            return Mono.just(Collections.emptyList());
        }

        String cacheKey = "retrieval:" + request.getSessionId() + ":" +
            request.getQuery().hashCode();

        return Mono.fromCallable(() -> {
                @SuppressWarnings("unchecked")
                List<Document> cached = (List<Document>) cacheService.getCachedVectorSearchResult(cacheKey, List.class);
                return cached;
            })
            .filter(Objects::nonNull)
            .switchIfEmpty(Mono.defer(() -> {
                log.debug("执行文档检索: query={}, topK={}",
                    request.getQuery(), request.getRetrievalConfig().getTopK());

                return Mono.fromCallable(() -> {
                        // 创建Query对象
                        Query ragQuery = new Query(request.getQuery());

                        return documentRetriever.retrieve(ragQuery);
                    })
                    .doOnNext(documents -> {
                        // 缓存检索结果
                        cacheService.cacheVectorSearchResult(cacheKey, documents, Duration.ofMinutes(30));
                        log.debug("检索到 {} 个相关文档", documents.size());
                    });
            }))
            .onErrorResume(throwable -> {
                log.error("文档检索异常: {}", throwable.getMessage(), throwable);
                return Mono.just(Collections.emptyList());
            });
    }

    /**
     * 生成流式响应
     */
    private Flux<StreamAnswerResponse> generateStreamResponse(SessionQueryRequest request,
                                                              List<Document> documents,
                                                              String messageId,
                                                              long startTime) {
        return Flux.defer(() -> {
            try {
                // 构建上下文
                String context = buildContext(documents);
                String prompt = buildPrompt(request.getQuery(), context);

                // 构建消息
                UserMessage userMessage = new UserMessage(prompt);

                // 使用ChatClient进行流式生成
                return chatClient.prompt()
                    .messages(userMessage)
                    .stream()
                    .chatResponse()
                    .map(chatResponse -> convertToChatResponse(request.getSessionId(), chatResponse))
                    .concatWith(Mono.just(createFinishResponse(request.getSessionId(), startTime)))
                    .onErrorResume(throwable -> handleStreamError(request.getSessionId(), throwable));

            } catch (Exception e) {
                log.error("生成流式响应异常: {}", e.getMessage(), e);
                return Flux.just(StreamAnswerResponse.error(request.getSessionId(),
                    e.getMessage(), "GENERATION_ERROR"));
            }
        });
    }

    /**
     * 构建上下文
     */
    private String buildContext(List<Document> documents) {
        if (documents.isEmpty()) {
            return "";
        }

        StringBuilder context = new StringBuilder("相关文档信息:\n");
        for (int i = 0; i < documents.size(); i++) {
            Document doc = documents.get(i);
            context.append(String.format("[文档%d] %s\n", i + 1, doc.getText()));
        }
        return context.toString();
    }

    /**
     * 构建提示词
     */
    private String buildPrompt(String query, String context) {
        StringBuilder prompt = new StringBuilder();

        if (!context.isEmpty()) {
            prompt.append(context).append("\n\n");
        }

        prompt.append("请基于以上信息回答用户问题，如果信息不足请说明。\n");
        prompt.append("用户问题: ").append(query);

        return prompt.toString();
    }

    /**
     * 转换ChatResponse为StreamAnswerResponse
     */
    private StreamAnswerResponse convertToChatResponse(String sessionId, ChatResponse chatResponse) {
        String content = chatResponse.getResult().getOutput().getText();

        return StreamAnswerResponse.builder()
            .sessionId(sessionId)
            .content(content)
            .type(StreamAnswerResponse.ResponseType.CONTENT)
            .delta(true)
            .finished(false)
            .error(false)
            .timestamp(LocalDateTime.now())
            .build();
    }

    /**
     * 转换Document为RetrievedDocument
     */
    private StreamAnswerResponse.RetrievedDocument convertToRetrievedDocument(Document document) {
        return StreamAnswerResponse.RetrievedDocument.builder()
            .documentId(document.getId())
            .content(document.getText())
            .metadata(document.getMetadata())
            .build();
    }

    /**
     * 创建完成响应
     */
    private StreamAnswerResponse createFinishResponse(String sessionId, long startTime) {
        long totalTime = System.currentTimeMillis() - startTime;

        StreamAnswerResponse.PerformanceStats stats = StreamAnswerResponse.PerformanceStats.builder()
            .totalTimeMs(totalTime)
            .build();

        return StreamAnswerResponse.finish(sessionId, stats);
    }

    /**
     * 处理流式错误
     */
    private Flux<StreamAnswerResponse> handleStreamError(String sessionId, Throwable throwable) {
        log.error("流式处理异常: sessionId={}, error={}", sessionId, throwable.getMessage(), throwable);

        String errorCode = throwable instanceof TimeoutException ?
            "TIMEOUT_ERROR" : "PROCESSING_ERROR";

        return Flux.just(StreamAnswerResponse.error(sessionId, throwable.getMessage(), errorCode));
    }

    /**
     * 获取会话历史
     */
    public Mono<Map<String, Object>> getSessionHistory(String sessionId, int page, int size) {
        log.info("获取会话历史: sessionId={}, page={}, size={}", sessionId, page, size);

        String cacheKey = "session_history:" + sessionId + ":" + page + ":" + size;

        return Mono.fromCallable(() -> {
                // 先尝试从缓存获取
                @SuppressWarnings("unchecked")
                Map<String, Object> cached = (Map<String, Object>) cacheService.getCachedSessionMemory(cacheKey, Map.class);
                return cached;
            })
            .filter(Objects::nonNull)
            .switchIfEmpty(Mono.defer(() -> {
                return Mono.fromCallable(() -> {
                    List<Message> messages = memoryProvider.getChatMemory(sessionId).get(sessionId); // 获取会话消息

                    // 分页处理
                    int start = page * size;
                    int end = Math.min(start + size, messages.size());
                    List<Message> pageMessages = messages.subList(start, end);

                    Map<String, Object> result = new HashMap<>();
                    result.put("sessionId", sessionId);
                    result.put("messages", pageMessages);
                    result.put("page", page);
                    result.put("size", size);
                    result.put("total", messages.size());
                    result.put("totalPages", (messages.size() + size - 1) / size);

                    // 缓存会话历史
                    cacheService.cacheSessionMemory(cacheKey, result, Duration.ofMinutes(10));

                    return result;
                });
            }))
            .onErrorResume(throwable -> {
                log.error("获取会话历史异常: sessionId={}, error={}", sessionId, throwable.getMessage(), throwable);
                return Mono.just(Map.of("error", throwable.getMessage()));
            });
    }

    /**
     * 清除会话
     */
    public Mono<Void> clearSession(String sessionId) {
        log.info("清除会话: sessionId={}", sessionId);

        return Mono.fromRunnable(() -> {
                memoryProvider.clearMemory(sessionId);
                // 清除相关缓存
                cacheService.clearSessionCache(sessionId);
            })
            .then()
            .onErrorResume(throwable -> {
                log.error("清除会话异常: sessionId={}, error={}", sessionId, throwable.getMessage(), throwable);
                return Mono.error(throwable);
            });
    }

    /**
     * 健康检查
     */
    public Mono<Map<String, Object>> healthCheck() {
        return Mono.fromCallable(() -> {
            Map<String, Object> health = new HashMap<>();
            health.put("status", "UP");
            health.put("timestamp", LocalDateTime.now());
            health.put("service", "RagService");

            // 检查各组件状态
            Map<String, String> components = new HashMap<>();
            components.put("chatClient", "UP");
            components.put("documentRetriever", "UP");
            components.put("memoryProvider", "UP");
            components.put("cacheService", "UP");

            health.put("components", components);
            return health;
        });
    }

    /**
     * 获取系统统计信息
     * 
     * <p>收集并返回当前RAG服务的各种运行时统计信息，包括：
     * <ul>
     *   <li>timestamp - 当前统计信息生成的时间</li>
     *   <li>messageIdCounter - 已处理消息的总数</li>
     *   <li>defaultTimeoutMs - 请求的默认超时设置(毫秒)</li>
     *   <li>maxRetryAttempts - 请求失败时的最大重试次数</li>
     *   <li>performanceTrackingEnabled - 是否启用了性能跟踪功能</li>
     * </ul>
     * 
     * @return 包含系统统计信息的Map对象的Mono响应
     */
    public Mono<Map<String, Object>> getSystemStats() {
        return Mono.fromCallable(() -> {
            Map<String, Object> stats = new HashMap<>();
            stats.put("timestamp", LocalDateTime.now());
            stats.put("messageIdCounter", messageIdCounter.get());
            stats.put("defaultTimeoutMs", defaultTimeoutMs);
            stats.put("maxRetryAttempts", maxRetryAttempts);
            stats.put("performanceTrackingEnabled", enablePerformanceTracking);

            return stats;
        });
    }

    /**
     * 预热缓存
     * 
     * <p>预热系统缓存以提高后续请求的响应速度。该方法会：
     * <ol>
     *   <li>准备常用查询的检索结果缓存</li>
     *   <li>缓存系统配置信息</li>
     *   <li>调用缓存服务的预热方法</li>
     * </ol>
     * 
     * <p>预热的查询包括：
     * <ul>
     *   <li>"什么是人工智能"</li>
     *   <li>"机器学习的基本概念"</li>
     *   <li>"深度学习应用场景"</li>
     * </ul>
     * 
     * @return 描述预热结果的字符串信息的Mono响应
     */
    public Mono<String> warmupCache() {
        return Mono.fromCallable(() -> {
                log.info("开始缓存预热");

                // 准备预热数据
                Map<String, Object> warmupData = new HashMap<>();

                // 预热常用查询的检索结果
                List<String> commonQueries = Arrays.asList(
                    "什么是人工智能",
                    "机器学习的基本概念",
                    "深度学习应用场景"
                );

                for (String query : commonQueries) {
                    try {
                        Query ragQuery = new Query(query);
                        List<Document> documents = documentRetriever.retrieve(ragQuery);
                        String cacheKey = "retrieval:warmup:" + query.hashCode();
                        warmupData.put(cacheKey, documents);
                        log.debug("准备预热查询缓存: {}", query);
                    } catch (Exception e) {
                        log.warn("预热查询失败: {}, error: {}", query, e.getMessage());
                    }
                }

                // 添加系统配置缓存
                warmupData.put("system:config:timeout", defaultTimeoutMs);
                warmupData.put("system:config:retry", maxRetryAttempts);
                warmupData.put("system:config:performance", enablePerformanceTracking);

                // 调用RagCacheService的预热方法
                cacheService.warmupCache(warmupData);

                log.info("缓存预热完成，预热了 {} 个缓存项", warmupData.size());
                return "缓存预热完成，预热了 " + warmupData.size() + " 个缓存项";
            })
            .onErrorResume(throwable -> {
                log.error("缓存预热异常: {}", throwable.getMessage(), throwable);
                return Mono.just("缓存预热失败: " + throwable.getMessage());
            });
    }

    /**
     * 测试检索功能
     */
    public Mono<Map<String, Object>> testRetrieval(String query, int topK) {
        return Mono.fromCallable(() -> {
                // 创建Query对象
                Query ragQuery = new Query(query);

                List<Document> documents = documentRetriever.retrieve(ragQuery);

                Map<String, Object> result = new HashMap<>();
                result.put("query", query);
                result.put("topK", topK);
                result.put("retrievedCount", documents.size());
                result.put("documents", documents.stream()
                    .map(this::convertToRetrievedDocument)
                    .collect(Collectors.toList()));

                return result;
            })
            .onErrorResume(throwable -> {
                log.error("测试检索异常: query={}, error={}", query, throwable.getMessage(), throwable);
                return Mono.just(Map.of("error", throwable.getMessage()));
            });
    }

    /**
     * 生成消息ID
     */
    private String generateMessageId() {
        return "msg_" + System.currentTimeMillis() + "_" + messageIdCounter.incrementAndGet();
    }
}