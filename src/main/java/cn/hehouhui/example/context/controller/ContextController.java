package cn.hehouhui.example.context.controller;

import cn.hehouhui.example.context.service.ContextEngineService;
import cn.hehouhui.example.context.model.ContextInfo;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Mono;

import java.util.Map;

/**
 * 上下文信息API控制器
 * 提供查看和管理不同类型上下文信息的接口
 * 
 * @author HeHui
 * @date 2025-01-15
 */
@RestController
@RequestMapping("/api/context")
@Tag(name = "上下文管理", description = "上下文信息查看和管理接口")
public class ContextController {

    private static final Logger log = LoggerFactory.getLogger(ContextController.class);
    private final ContextEngineService contextEngineService;
    
    public ContextController(ContextEngineService contextEngineService) {
        this.contextEngineService = contextEngineService;
    }

    /**
     * 获取会话上下文信息
     */
    @GetMapping("/session/{sessionId}")
    @Operation(summary = "获取会话上下文信息", description = "获取指定会话的完整上下文信息")
    public ResponseEntity<ContextInfo> getSessionContext(
            @Parameter(description = "会话ID", required = true)
            @PathVariable String sessionId,
            @Parameter(description = "用户ID", required = false)
            @RequestParam(required = false) String userId,
            @Parameter(description = "查询内容", required = false)
            @RequestParam(required = false, defaultValue = "") String query) {
        
        return contextEngineService.getContextInfo(sessionId, userId, query)
            .map(ResponseEntity::ok)
            .defaultIfEmpty(ResponseEntity.notFound().build())
            .block();
    }

    /**
     * 获取会话统计信息
     */
    @GetMapping("/session/{sessionId}/stats")
    @Operation(summary = "获取会话统计信息", description = "获取会话的统计数据")
    public ResponseEntity<Map<String, Object>> getSessionStats(
            @Parameter(description = "会话ID", required = true)
            @PathVariable String sessionId) {
        
        Map<String, Object> stats = contextEngineService.getSessionStats(sessionId);
        return ResponseEntity.ok(stats);
    }

    /**
     * 获取用户统计信息
     */
    @GetMapping("/user/{userId}/stats")
    @Operation(summary = "获取用户统计信息", description = "获取用户的上下文统计数据")
    public Mono<ResponseEntity<Map<String, Object>>> getUserStats(
            @Parameter(description = "用户ID", required = true)
            @PathVariable String userId) {
        
        return contextEngineService.getUserStats(userId)
            .map(ResponseEntity::ok)
            .defaultIfEmpty(ResponseEntity.notFound().build());
    }

    /**
     * 获取用户画像信息
     */
    @GetMapping("/user/{userId}/profile")
    @Operation(summary = "获取用户画像", description = "获取用户的详细画像信息")
    public Mono<ResponseEntity<Map<String, Object>>> getUserProfile(
            @Parameter(description = "用户ID", required = true)
            @PathVariable String userId) {
        
        return contextEngineService.getUserStats(userId)
            .map(stats -> {
                // 提取用户画像相关信息
                Map<String, Object> profile = Map.of(
                    "userId", userId,
                    "totalInteractions", stats.getOrDefault("totalInteractions", 0),
                    "lastInteraction", stats.getOrDefault("lastInteraction", null),
                    "preferences", stats.getOrDefault("preferences", Map.of()),
                    "interests", stats.getOrDefault("interests", java.util.List.of()),
                    "episodicMemoryCount", stats.getOrDefault("episodicMemoryCount", 0),
                    "semanticMemoryCount", stats.getOrDefault("semanticMemoryCount", 0)
                );
                return ResponseEntity.ok(profile);
            })
            .defaultIfEmpty(ResponseEntity.notFound().build());
    }

    /**
     * 获取用户的情节记忆
     */
    @GetMapping("/user/{userId}/episodic")
    @Operation(summary = "获取用户情节记忆", description = "获取用户的情节记忆列表")
    public Mono<ResponseEntity<Map<String, Object>>> getUserEpisodicMemories(
            @Parameter(description = "用户ID", required = true)
            @PathVariable String userId,
            @Parameter(description = "页码", required = false)
            @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "每页大小", required = false)
            @RequestParam(defaultValue = "10") int size) {
        
        // 这里应该调用EpisodicMemoryManager获取详细的情节记忆
        // 暂时返回基础信息
        return Mono.just(ResponseEntity.ok(Map.of(
            "userId", userId,
            "page", page,
            "size", size,
            "memories", java.util.List.of(),
            "total", 0,
            "message", "情节记忆功能开发中"
        )));
    }

    /**
     * 获取用户的语义记忆
     */
    @GetMapping("/user/{userId}/semantic")
    @Operation(summary = "获取用户语义记忆", description = "获取用户的语义记忆列表")
    public Mono<ResponseEntity<Map<String, Object>>> getUserSemanticMemories(
            @Parameter(description = "用户ID", required = true)
            @PathVariable String userId,
            @Parameter(description = "查询关键词", required = false)
            @RequestParam(required = false) String query,
            @Parameter(description = "返回数量", required = false)
            @RequestParam(defaultValue = "10") int limit) {
        
        // 这里应该调用SemanticMemoryManager获取详细的语义记忆
        // 暂时返回基础信息
        return Mono.just(ResponseEntity.ok(Map.of(
            "userId", userId,
            "query", query != null ? query : "",
            "limit", limit,
            "memories", java.util.List.of(),
            "message", "语义记忆功能开发中"
        )));
    }

    /**
     * 清理过期的会话上下文
     */
    @PostMapping("/cleanup")
    @Operation(summary = "清理过期上下文", description = "清理过期的会话上下文")
    public ResponseEntity<Map<String, Object>> cleanupExpiredContexts() {
        try {
            contextEngineService.cleanupExpiredContexts();
            return ResponseEntity.ok(Map.of(
                "success", true,
                "message", "过期上下文清理完成",
                "timestamp", java.time.LocalDateTime.now()
            ));
        } catch (Exception e) {
            log.error("清理过期上下文失败: {}", e.getMessage(), e);
            return ResponseEntity.internalServerError().body(Map.of(
                "success", false,
                "message", "清理失败: " + e.getMessage(),
                "timestamp", java.time.LocalDateTime.now()
            ));
        }
    }

    /**
     * 获取上下文引擎状态
     */
    @GetMapping("/status")
    @Operation(summary = "获取上下文引擎状态", description = "获取上下文引擎的运行状态")
    public ResponseEntity<Map<String, Object>> getContextEngineStatus() {
        return ResponseEntity.ok(Map.of(
            "status", "running",
            "timestamp", java.time.LocalDateTime.now(),
            "version", "1.0.0",
            "features", java.util.List.of(
                "工作记忆管理",
                "用户画像",
                "情节记忆",
                "语义记忆",
                "会话上下文"
            )
        ));
    }

    /**
     * 测试上下文获取
     */
    @PostMapping("/test")
    @Operation(summary = "测试上下文获取", description = "测试上下文信息获取功能")
    public Mono<ResponseEntity<Map<String, Object>>> testContextRetrieval(
            @Parameter(description = "测试会话ID")
            @RequestParam String sessionId,
            @Parameter(description = "测试用户ID", required = false)
            @RequestParam(required = false) String userId,
            @Parameter(description = "测试查询")
            @RequestParam String query) {
        
        return contextEngineService.getContextInfo(sessionId, userId, query)
            .map(contextInfo -> {
                Map<String, Object> result = Map.of(
                    "success", true,
                    "sessionId", sessionId,
                    "userId", userId != null ? userId : "未提供",
                    "query", query,
                    "hasUserContext", contextInfo.hasUserContext(),
                    "hasConversationHistory", contextInfo.hasConversationHistory(),
                    "contextSummary", contextInfo.getContextSummary(),
                    "timestamp", java.time.LocalDateTime.now()
                );
                return ResponseEntity.ok(result);
            })
            .onErrorResume(error -> {
                log.error("测试上下文获取失败: {}", error.getMessage(), error);
                Map<String, Object> errorResult = Map.of(
                    "success", false,
                    "error", error.getMessage(),
                    "timestamp", java.time.LocalDateTime.now()
                );
                return Mono.just(ResponseEntity.internalServerError().body(errorResult));
            });
    }
}