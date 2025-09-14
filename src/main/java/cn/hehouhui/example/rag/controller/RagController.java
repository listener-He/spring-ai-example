package cn.hehouhui.example.rag.controller;

import cn.hehouhui.example.rag.dto.SessionQueryRequest;
import cn.hehouhui.example.rag.dto.StreamAnswerResponse;
import cn.hehouhui.example.rag.service.RagService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.Map;

/**
 * RAG检索控制器
 * 提供基于检索增强生成的问答接口，支持流式响应
 * 
 * @author HeHui
 * @date 2025-08-15
 */
@RestController
@RequestMapping("/api/v1")
@Tag(name = "RAG检索", description = "检索增强生成问答接口")
public class RagController {
    
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(RagController.class);

    private final RagService ragService;

    public RagController(RagService ragService) {
        this.ragService = ragService;
    }

    /**
     * 流式问答接口
     * 支持Server-Sent Events (SSE)流式响应
     */
    @PostMapping(value = "/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(summary = "流式问答", description = "基于RAG的流式问答，支持实时响应")
    public Flux<StreamAnswerResponse> streamChat(
            @Valid @RequestBody SessionQueryRequest request) {
        
        log.info("收到流式问答请求: sessionId={}, query={}", 
                request.getSessionId(), request.getQuery());
        
        return ragService.streamAnswer(request)
                .doOnNext(response -> log.debug("流式响应: {}", response))
                .doOnComplete(() -> log.info("流式响应完成: sessionId={}", request.getSessionId()))
                .doOnError(error -> log.error("流式响应异常: sessionId={}, error={}", 
                        request.getSessionId(), error.getMessage(), error))
                .onErrorResume(error -> {
                    // 错误处理，返回错误响应
                    StreamAnswerResponse errorResponse = StreamAnswerResponse.builder()
                            .sessionId(request.getSessionId())
                            .content("抱歉，处理您的请求时出现了错误，请稍后重试。")
                            .error(true)
                            .errorMessage(error.getMessage())
                            .finished(true)
                            .build();
                    return Flux.just(errorResponse);
                });
    }

    /**
     * 同步问答接口
     * 等待完整响应后返回
     */
    @PostMapping("/chat")
    @Operation(summary = "同步问答", description = "基于RAG的同步问答，返回完整答案")
    public Mono<ResponseEntity<StreamAnswerResponse>> chat(
            @Valid @RequestBody SessionQueryRequest request) {
        
        log.info("收到同步问答请求: sessionId={}, query={}", 
                request.getSessionId(), request.getQuery());
        
        return ragService.answer(request)
                .doOnNext(response -> log.info("同步响应完成: sessionId={}", request.getSessionId()))
                .doOnError(error -> log.error("同步响应异常: sessionId={}, error={}", 
                        request.getSessionId(), error.getMessage(), error))
                .map(ResponseEntity::ok)
                .onErrorReturn(ResponseEntity.internalServerError().build());
    }

    /**
     * 获取会话历史
     */
    @GetMapping("/sessions/{sessionId}/history")
    @Operation(summary = "获取会话历史", description = "获取指定会话的对话历史记录")
    public Mono<ResponseEntity<Map<String, Object>>> getSessionHistory(
            @Parameter(description = "会话ID") @PathVariable String sessionId,
            @Parameter(description = "页码") @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "每页大小") @RequestParam(defaultValue = "20") int size) {
        
        log.info("获取会话历史: sessionId={}, page={}, size={}", sessionId, page, size);
        
        return ragService.getSessionHistory(sessionId, page, size)
                .doOnNext(history -> log.debug("会话历史: sessionId={}, count={}", 
                        sessionId, history.get("total")))
                .map(ResponseEntity::ok)
                .onErrorReturn(ResponseEntity.internalServerError().build());
    }

    /**
     * 清除会话历史
     */
    @DeleteMapping("/sessions/{sessionId}")
    @Operation(summary = "清除会话", description = "清除指定会话的所有历史记录")
    public Mono<ResponseEntity<Void>> clearSession(
            @Parameter(description = "会话ID") @PathVariable String sessionId) {
        
        log.info("清除会话: sessionId={}", sessionId);
        
        return ragService.clearSession(sessionId)
                .doOnSuccess(v -> log.info("会话清除完成: sessionId={}", sessionId))
                .doOnError(error -> log.error("会话清除异常: sessionId={}, error={}", 
                        sessionId, error.getMessage(), error))
                .then(Mono.just(ResponseEntity.ok().<Void>build()))
                .onErrorReturn(ResponseEntity.internalServerError().build());
    }

    /**
     * 健康检查接口
     */
    @GetMapping("/health")
    @Operation(summary = "健康检查", description = "检查RAG服务健康状态")
    public Mono<ResponseEntity<Map<String, Object>>> health() {
        return ragService.healthCheck()
                .map(ResponseEntity::ok)
                .onErrorReturn(ResponseEntity.internalServerError().build());
    }

    /**
     * 获取系统统计信息
     */
    @GetMapping("/stats")
    @Operation(summary = "系统统计", description = "获取RAG系统运行统计信息")
    public Mono<ResponseEntity<Map<String, Object>>> getStats() {
        return ragService.getSystemStats()
                .map(ResponseEntity::ok)
                .onErrorReturn(ResponseEntity.internalServerError().build());
    }

    /**
     * 预热缓存接口
     */
    @PostMapping("/cache/warmup")
    @Operation(summary = "预热缓存", description = "预热RAG系统缓存，提升响应速度")
    public Mono<ResponseEntity<Map<String, String>>> warmupCache() {
        log.info("开始预热缓存");
        
        return ragService.warmupCache()
                .doOnSuccess(result -> log.info("缓存预热完成: {}", result))
                .doOnError(error -> log.error("缓存预热异常: {}", error.getMessage(), error))
                .map(result -> ResponseEntity.ok(Map.of("status", "success", "message", result)))
                .onErrorReturn(ResponseEntity.internalServerError()
                        .body(Map.of("status", "error", "message", "缓存预热失败")));
    }

    /**
     * 测试向量检索接口
     */
    @PostMapping("/test/retrieval")
    @Operation(summary = "测试检索", description = "测试向量检索功能")
    public Mono<ResponseEntity<Map<String, Object>>> testRetrieval(
            @Parameter(description = "查询文本") @RequestParam String query,
            @Parameter(description = "返回数量") @RequestParam(defaultValue = "5") int topK) {
        
        log.info("测试向量检索: query={}, topK={}", query, topK);
        
        return ragService.testRetrieval(query, topK)
                .doOnNext(result -> log.debug("检索测试结果: {}", result))
                .map(ResponseEntity::ok)
                .onErrorReturn(ResponseEntity.internalServerError().build());
    }

    /**
     * 全局异常处理
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, String>> handleException(Exception e) {
        log.error("控制器异常: {}", e.getMessage(), e);
        return ResponseEntity.internalServerError()
                .body(Map.of(
                        "error", "Internal Server Error",
                        "message", e.getMessage() != null ? e.getMessage() : "Unknown error",
                        "timestamp", String.valueOf(System.currentTimeMillis())
                ));
    }

    /**
     * 参数验证异常处理
     */
    @ExceptionHandler(org.springframework.web.bind.MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, String>> handleValidationException(
            org.springframework.web.bind.MethodArgumentNotValidException e) {
        
        log.warn("参数验证异常: {}", e.getMessage());
        
        String errorMessage = e.getBindingResult().getFieldErrors().stream()
                .map(error -> error.getField() + ": " + error.getDefaultMessage())
                .reduce((a, b) -> a + "; " + b)
                .orElse("参数验证失败");
        
        return ResponseEntity.badRequest()
                .body(Map.of(
                        "error", "Validation Error",
                        "message", errorMessage,
                        "timestamp", String.valueOf(System.currentTimeMillis())
                ));
    }
}