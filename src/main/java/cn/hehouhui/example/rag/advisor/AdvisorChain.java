package cn.hehouhui.example.rag.advisor;

import jakarta.annotation.PostConstruct;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;

/**
 * Advisor链管理器
 * 负责管理和协调多个Advisor的执行顺序、依赖关系和性能监控
 * 
 * @author HeHui
 * @date 2025-08-15
 */
@Component
public class AdvisorChain {

    private static final Logger log = LoggerFactory.getLogger(AdvisorChain.class);

    private final List<CallAdvisor> advisors;

    public AdvisorChain(List<CallAdvisor> advisors) {
        this.advisors = advisors;
    }

    @Value("${rag.advisor.chain.enabled:true}")
    private boolean enabled;

    @Value("${rag.advisor.chain.performance-monitoring.enabled:true}")
    private boolean performanceMonitoringEnabled;

    @Value("${rag.advisor.chain.dependency-validation.enabled:true}")
    private boolean dependencyValidationEnabled;

    @Value("${rag.advisor.chain.parallel-execution.enabled:false}")
    private boolean parallelExecutionEnabled;

    @Value("${rag.advisor.chain.timeout-ms:30000}")
    private long timeoutMs;

    @Value("${rag.advisor.chain.retry.enabled:true}")
    private boolean retryEnabled;

    @Value("${rag.advisor.chain.retry.max-attempts:3}")
    private int maxRetryAttempts;

    @Value("${rag.advisor.chain.circuit-breaker.enabled:true}")
    private boolean circuitBreakerEnabled;

    @Value("${rag.advisor.chain.circuit-breaker.failure-threshold:5}")
    private int circuitBreakerFailureThreshold;

    @Value("${rag.advisor.chain.circuit-breaker.recovery-timeout-ms:60000}")
    private long circuitBreakerRecoveryTimeoutMs;

    // 性能监控数据
    private final Map<String, AdvisorStats> advisorStats = new ConcurrentHashMap<>();
    
    // 熔断器状态
    private final Map<String, CircuitBreakerState> circuitBreakerStates = new ConcurrentHashMap<>();
    
    // 依赖关系映射
    private final Map<String, Set<String>> advisorDependencies = new ConcurrentHashMap<>();
    
    // 执行顺序缓存
    private List<CallAdvisor> orderedAdvisors;

    @PostConstruct
    public void initialize() {
        if (!enabled) {
            log.info("Advisor链管理器已禁用");
            return;
        }

        log.info("初始化Advisor链管理器");
        
        // 初始化有序Advisor列表
        initializeOrderedAdvisors();
        
        // 验证依赖关系
        if (dependencyValidationEnabled) {
            validateDependencies();
        }
        
        // 初始化性能监控
        if (performanceMonitoringEnabled) {
            initializePerformanceMonitoring();
        }
        
        // 初始化熔断器
        if (circuitBreakerEnabled) {
            initializeCircuitBreakers();
        }
        
        log.info("Advisor链管理器初始化完成，共加载{}个Advisor", advisors.size());
        logAdvisorChain();
    }

    /**
     * 获取有序的Advisor列表
     */
    public List<CallAdvisor> getOrderedAdvisors() {
        if (!enabled) {
            return Collections.emptyList();
        }
        return new ArrayList<>(orderedAdvisors);
    }

    /**
     * 获取启用的Advisor列表
     */
    public List<CallAdvisor> getEnabledAdvisors() {
        if (!enabled) {
            return Collections.emptyList();
        }
        
        return orderedAdvisors.stream()
                .filter(this::isAdvisorEnabled)
                .filter(this::isCircuitBreakerOpen)
                .collect(Collectors.toList());
    }

    /**
     * 执行Advisor链，支持重试和超时控制
     */
    public void executeAdvisorChain(Runnable advisorExecution, String advisorName) {
        if (!enabled) {
            return;
        }

        int attempts = 0;
        long startTime = System.currentTimeMillis();
        
        while (attempts < (retryEnabled ? maxRetryAttempts : 1)) {
            attempts++;
            
            try {
                // 检查超时
                if (System.currentTimeMillis() - startTime > timeoutMs) {
                    throw new RuntimeException("Advisor执行超时: " + advisorName);
                }
                
                // 执行Advisor
                if (parallelExecutionEnabled) {
                    // 并行执行逻辑
                    executeAdvisorInParallel(advisorExecution, advisorName);
                } else {
                    // 串行执行
                    advisorExecution.run();
                }
                
                // 执行成功，记录统计信息
                long executionTime = System.currentTimeMillis() - startTime;
                recordAdvisorExecution(advisorName, executionTime, true, null);
                return;
                
            } catch (Exception e) {
                long executionTime = System.currentTimeMillis() - startTime;
                String errorMsg = e.getMessage();
                
                if (attempts >= (retryEnabled ? maxRetryAttempts : 1)) {
                    // 最后一次尝试失败，记录错误
                    recordAdvisorExecution(advisorName, executionTime, false, errorMsg);
                    log.error("Advisor执行失败，已达到最大重试次数: {} (attempts: {})", advisorName, attempts, e);
                    throw e;
                } else {
                    // 重试
                    log.warn("Advisor执行失败，准备重试: {} (attempt: {}/{})", advisorName, attempts, maxRetryAttempts, e);
                    try {
                        Thread.sleep(1000 * attempts); // 指数退避
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        throw new RuntimeException("重试等待被中断", ie);
                    }
                }
            }
        }
    }

    /**
     * 记录Advisor执行统计
     */
    public void recordAdvisorExecution(String advisorName, long executionTimeMs, boolean success, String error) {
        if (!performanceMonitoringEnabled) {
            return;
        }

        AdvisorStats stats = advisorStats.computeIfAbsent(advisorName, k -> new AdvisorStats(advisorName));
        stats.recordExecution(executionTimeMs, success, error);
        
        // 更新熔断器状态
        if (circuitBreakerEnabled) {
            updateCircuitBreakerState(advisorName, success);
        }
        
        log.debug("记录Advisor执行统计: name={}, time={}ms, success={}, error={}", 
                advisorName, executionTimeMs, success, error);
    }

    /**
     * 获取Advisor统计信息
     */
    public Map<String, AdvisorStats> getAdvisorStats() {
        return new HashMap<>(advisorStats);
    }

    /**
     * 获取链统计信息
     */
    public ChainStats getChainStats() {
        ChainStats.ChainStatsBuilder builder = ChainStats.builder();
        
        builder.totalAdvisors(advisors.size())
               .enabledAdvisors(getEnabledAdvisors().size())
               .performanceMonitoringEnabled(performanceMonitoringEnabled)
               .circuitBreakerEnabled(circuitBreakerEnabled);
        
        if (performanceMonitoringEnabled) {
            long totalExecutions = advisorStats.values().stream()
                    .mapToLong(AdvisorStats::getTotalExecutions)
                    .sum();
            
            double averageExecutionTime = advisorStats.values().stream()
                    .mapToDouble(AdvisorStats::getAverageExecutionTime)
                    .average()
                    .orElse(0.0);
            
            long totalErrors = advisorStats.values().stream()
                    .mapToLong(AdvisorStats::getErrorCount)
                    .sum();
            
            builder.totalExecutions(totalExecutions)
                   .averageExecutionTime(averageExecutionTime)
                   .totalErrors(totalErrors);
        }
        
        return builder.build();
    }

    /**
     * 重置统计信息
     */
    public void resetStats() {
        advisorStats.clear();
        circuitBreakerStates.clear();
        log.info("Advisor链统计信息已重置");
    }

    /**
     * 获取健康状态
     */
    public ChainHealthStatus getHealthStatus() {
        ChainHealthStatus.ChainHealthStatusBuilder builder = ChainHealthStatus.builder();
        
        builder.enabled(enabled)
               .totalAdvisors(advisors.size())
               .healthyAdvisors(0)
               .unhealthyAdvisors(0);
        
        if (!enabled) {
            return builder.status("DISABLED").build();
        }
        
        int healthyCount = 0;
        int unhealthyCount = 0;
        
        for (CallAdvisor advisor : advisors) {
            String advisorName = advisor.getName();
            boolean isHealthy = isAdvisorHealthy(advisorName);
            
            if (isHealthy) {
                healthyCount++;
            } else {
                unhealthyCount++;
            }
        }
        
        builder.healthyAdvisors(healthyCount)
               .unhealthyAdvisors(unhealthyCount);
        
        String status = unhealthyCount == 0 ? "HEALTHY" : 
                       healthyCount == 0 ? "UNHEALTHY" : "DEGRADED";
        
        return builder.status(status).build();
    }

    /**
     * 手动触发熔断器
     */
    public void triggerCircuitBreaker(String advisorName) {
        if (!circuitBreakerEnabled) {
            return;
        }
        
        CircuitBreakerState state = circuitBreakerStates.get(advisorName);
        if (state != null) {
            state.open();
            log.warn("手动触发Advisor熔断器: {}", advisorName);
        }
    }

    /**
     * 重置熔断器
     */
    public void resetCircuitBreaker(String advisorName) {
        if (!circuitBreakerEnabled) {
            return;
        }
        
        CircuitBreakerState state = circuitBreakerStates.get(advisorName);
        if (state != null) {
            state.reset();
            log.info("重置Advisor熔断器: {}", advisorName);
        }
    }

    // 私有方法实现
    
    private void initializeOrderedAdvisors() {
        orderedAdvisors = advisors.stream()
                .sorted(Comparator.comparingInt(advisor -> {
                    if (advisor instanceof Ordered) {
                        return ((Ordered) advisor).getOrder();
                    }
                    return Ordered.LOWEST_PRECEDENCE;
                }))
                .collect(Collectors.toList());
        
        log.debug("初始化有序Advisor列表完成，顺序: {}", 
                orderedAdvisors.stream()
                        .map(CallAdvisor::getName)
                        .collect(Collectors.joining(" -> ")));
    }
    
    private void validateDependencies() {
        // 简化的依赖验证实现
        Set<String> advisorNames = advisors.stream()
                .map(CallAdvisor::getName)
                .collect(Collectors.toSet());
        
        for (Map.Entry<String, Set<String>> entry : advisorDependencies.entrySet()) {
            String advisorName = entry.getKey();
            Set<String> dependencies = entry.getValue();
            
            for (String dependency : dependencies) {
                if (!advisorNames.contains(dependency)) {
                    log.warn("Advisor依赖验证失败: {} 依赖的 {} 不存在", advisorName, dependency);
                }
            }
        }
        
        log.debug("Advisor依赖关系验证完成");
    }
    
    private void initializePerformanceMonitoring() {
        for (CallAdvisor advisor : advisors) {
            advisorStats.put(advisor.getName(), new AdvisorStats(advisor.getName()));
        }
        log.debug("性能监控初始化完成");
    }
    
    private void initializeCircuitBreakers() {
        for (CallAdvisor advisor : advisors) {
            circuitBreakerStates.put(advisor.getName(), 
                    new CircuitBreakerState(advisor.getName(), 
                            circuitBreakerFailureThreshold, 
                            circuitBreakerRecoveryTimeoutMs));
        }
        log.debug("熔断器初始化完成");
    }
    
    private boolean isAdvisorEnabled(CallAdvisor advisor) {
        // 可以根据配置或其他条件判断Advisor是否启用
        return true;
    }
    
    private boolean isCircuitBreakerOpen(CallAdvisor advisor) {
        if (!circuitBreakerEnabled) {
            return true;
        }
        
        CircuitBreakerState state = circuitBreakerStates.get(advisor.getName());
        return state == null || !state.isOpen();
    }
    
    private boolean isAdvisorHealthy(String advisorName) {
        AdvisorStats stats = advisorStats.get(advisorName);
        if (stats == null) {
            return true;
        }
        
        // 简化的健康检查：错误率低于50%
        return stats.getErrorRate() < 0.5;
    }
    
    private void updateCircuitBreakerState(String advisorName, boolean success) {
        CircuitBreakerState state = circuitBreakerStates.get(advisorName);
        if (state != null) {
            if (success) {
                state.recordSuccess();
            } else {
                state.recordFailure();
            }
        }
    }
    
    /**
     * 并行执行Advisor
     */
    private void executeAdvisorInParallel(Runnable advisorExecution, String advisorName) {
        CompletableFuture<Void> future = CompletableFuture.runAsync(advisorExecution);
        
        try {
            // 设置超时时间
            future.get(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("Advisor并行执行被中断: " + advisorName, e);
        } catch (ExecutionException e) {
            throw new RuntimeException("Advisor并行执行异常: " + advisorName, e.getCause());
        } catch (TimeoutException e) {
            future.cancel(true);
            throw new RuntimeException("Advisor并行执行超时: " + advisorName, e);
        }
    }
    
    private void logAdvisorChain() {
        log.info("Advisor执行链:");
        for (int i = 0; i < orderedAdvisors.size(); i++) {
            CallAdvisor advisor = orderedAdvisors.get(i);
            int order = advisor instanceof Ordered ? ((Ordered) advisor).getOrder() : Ordered.LOWEST_PRECEDENCE;
            log.info("  {}. {} (order: {})", i + 1, advisor.getName(), order);
        }
    }

    // 内部类定义
    
    public static class AdvisorStats {
        private final String advisorName;
        private long totalExecutions;
        private long successCount;
        private long errorCount;
        private long totalExecutionTime;
        private long minExecutionTime = Long.MAX_VALUE;
        private long maxExecutionTime = 0;
        private LocalDateTime lastExecutionTime;
        private String lastError;

        public AdvisorStats(String advisorName) {
            this.advisorName = advisorName;
        }

        public synchronized void recordExecution(long executionTimeMs, boolean success, String error) {
            totalExecutions++;
            totalExecutionTime += executionTimeMs;
            
            if (executionTimeMs < minExecutionTime) {
                minExecutionTime = executionTimeMs;
            }
            if (executionTimeMs > maxExecutionTime) {
                maxExecutionTime = executionTimeMs;
            }
            
            if (success) {
                successCount++;
            } else {
                errorCount++;
                lastError = error;
            }
            
            lastExecutionTime = LocalDateTime.now();
        }

        // Getters
        public String getAdvisorName() { return advisorName; }
        public long getTotalExecutions() { return totalExecutions; }
        public long getSuccessCount() { return successCount; }
        public long getErrorCount() { return errorCount; }
        public double getSuccessRate() { return totalExecutions == 0 ? 0.0 : (double) successCount / totalExecutions; }
        public double getErrorRate() { return totalExecutions == 0 ? 0.0 : (double) errorCount / totalExecutions; }
        public double getAverageExecutionTime() { return totalExecutions == 0 ? 0.0 : (double) totalExecutionTime / totalExecutions; }
        public long getMinExecutionTime() { return minExecutionTime == Long.MAX_VALUE ? 0 : minExecutionTime; }
        public long getMaxExecutionTime() { return maxExecutionTime; }
        public LocalDateTime getLastExecutionTime() { return lastExecutionTime; }
        public String getLastError() { return lastError; }
    }
    
    public static class CircuitBreakerState {
        private final String advisorName;
        private final int failureThreshold;
        private final long recoveryTimeoutMs;
        
        private volatile boolean open = false;
        private volatile int failureCount = 0;
        private volatile LocalDateTime lastFailureTime;
        private volatile LocalDateTime openTime;

        public CircuitBreakerState(String advisorName, int failureThreshold, long recoveryTimeoutMs) {
            this.advisorName = advisorName;
            this.failureThreshold = failureThreshold;
            this.recoveryTimeoutMs = recoveryTimeoutMs;
        }

        public synchronized void recordSuccess() {
            failureCount = 0;
            if (open && shouldAttemptReset()) {
                reset();
            }
        }

        public synchronized void recordFailure() {
            failureCount++;
            lastFailureTime = LocalDateTime.now();
            
            if (failureCount >= failureThreshold && !open) {
                open();
            }
        }

        public synchronized void open() {
            open = true;
            openTime = LocalDateTime.now();
            log.warn("Advisor熔断器开启: {}", advisorName);
        }

        public synchronized void reset() {
            open = false;
            failureCount = 0;
            openTime = null;
            log.info("Advisor熔断器重置: {}", advisorName);
        }

        public boolean isOpen() {
            if (!open) {
                return false;
            }
            
            if (shouldAttemptReset()) {
                return false; // 允许尝试重置
            }
            
            return true;
        }

        private boolean shouldAttemptReset() {
            return openTime != null && 
                   LocalDateTime.now().isAfter(openTime.plusNanos(recoveryTimeoutMs * 1_000_000));
        }

        // Getters
        public String getAdvisorName() { return advisorName; }
        public boolean isCircuitOpen() { return open; }
        public int getFailureCount() { return failureCount; }
        public LocalDateTime getLastFailureTime() { return lastFailureTime; }
        public LocalDateTime getOpenTime() { return openTime; }
    }
    
    public static class ChainStats {
        private int totalAdvisors;
        private int enabledAdvisors;
        private boolean performanceMonitoringEnabled;
        private boolean circuitBreakerEnabled;
        private long totalExecutions;
        private double averageExecutionTime;
        private long totalErrors;

        public static ChainStatsBuilder builder() {
            return new ChainStatsBuilder();
        }

        // Getters and setters
        public int getTotalAdvisors() { return totalAdvisors; }
        public void setTotalAdvisors(int totalAdvisors) { this.totalAdvisors = totalAdvisors; }
        
        public int getEnabledAdvisors() { return enabledAdvisors; }
        public void setEnabledAdvisors(int enabledAdvisors) { this.enabledAdvisors = enabledAdvisors; }
        
        public boolean isPerformanceMonitoringEnabled() { return performanceMonitoringEnabled; }
        public void setPerformanceMonitoringEnabled(boolean performanceMonitoringEnabled) { this.performanceMonitoringEnabled = performanceMonitoringEnabled; }
        
        public boolean isCircuitBreakerEnabled() { return circuitBreakerEnabled; }
        public void setCircuitBreakerEnabled(boolean circuitBreakerEnabled) { this.circuitBreakerEnabled = circuitBreakerEnabled; }
        
        public long getTotalExecutions() { return totalExecutions; }
        public void setTotalExecutions(long totalExecutions) { this.totalExecutions = totalExecutions; }
        
        public double getAverageExecutionTime() { return averageExecutionTime; }
        public void setAverageExecutionTime(double averageExecutionTime) { this.averageExecutionTime = averageExecutionTime; }
        
        public long getTotalErrors() { return totalErrors; }
        public void setTotalErrors(long totalErrors) { this.totalErrors = totalErrors; }

        public static class ChainStatsBuilder {
            private int totalAdvisors;
            private int enabledAdvisors;
            private boolean performanceMonitoringEnabled;
            private boolean circuitBreakerEnabled;
            private long totalExecutions;
            private double averageExecutionTime;
            private long totalErrors;

            public ChainStatsBuilder totalAdvisors(int totalAdvisors) {
                this.totalAdvisors = totalAdvisors;
                return this;
            }

            public ChainStatsBuilder enabledAdvisors(int enabledAdvisors) {
                this.enabledAdvisors = enabledAdvisors;
                return this;
            }

            public ChainStatsBuilder performanceMonitoringEnabled(boolean performanceMonitoringEnabled) {
                this.performanceMonitoringEnabled = performanceMonitoringEnabled;
                return this;
            }

            public ChainStatsBuilder circuitBreakerEnabled(boolean circuitBreakerEnabled) {
                this.circuitBreakerEnabled = circuitBreakerEnabled;
                return this;
            }

            public ChainStatsBuilder totalExecutions(long totalExecutions) {
                this.totalExecutions = totalExecutions;
                return this;
            }

            public ChainStatsBuilder averageExecutionTime(double averageExecutionTime) {
                this.averageExecutionTime = averageExecutionTime;
                return this;
            }

            public ChainStatsBuilder totalErrors(long totalErrors) {
                this.totalErrors = totalErrors;
                return this;
            }

            public ChainStats build() {
                ChainStats stats = new ChainStats();
                stats.setTotalAdvisors(this.totalAdvisors);
                stats.setEnabledAdvisors(this.enabledAdvisors);
                stats.setPerformanceMonitoringEnabled(this.performanceMonitoringEnabled);
                stats.setCircuitBreakerEnabled(this.circuitBreakerEnabled);
                stats.setTotalExecutions(this.totalExecutions);
                stats.setAverageExecutionTime(this.averageExecutionTime);
                stats.setTotalErrors(this.totalErrors);
                return stats;
            }
        }
    }
    
    public static class ChainHealthStatus {
        private boolean enabled;
        private String status;
        private int totalAdvisors;
        private int healthyAdvisors;
        private int unhealthyAdvisors;

        public static ChainHealthStatusBuilder builder() {
            return new ChainHealthStatusBuilder();
        }

        // Getters and setters
        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
        
        public int getTotalAdvisors() { return totalAdvisors; }
        public void setTotalAdvisors(int totalAdvisors) { this.totalAdvisors = totalAdvisors; }
        
        public int getHealthyAdvisors() { return healthyAdvisors; }
        public void setHealthyAdvisors(int healthyAdvisors) { this.healthyAdvisors = healthyAdvisors; }
        
        public int getUnhealthyAdvisors() { return unhealthyAdvisors; }
        public void setUnhealthyAdvisors(int unhealthyAdvisors) { this.unhealthyAdvisors = unhealthyAdvisors; }

        public static class ChainHealthStatusBuilder {
            private boolean enabled;
            private String status;
            private int totalAdvisors;
            private int healthyAdvisors;
            private int unhealthyAdvisors;

            public ChainHealthStatusBuilder enabled(boolean enabled) {
                this.enabled = enabled;
                return this;
            }

            public ChainHealthStatusBuilder status(String status) {
                this.status = status;
                return this;
            }

            public ChainHealthStatusBuilder totalAdvisors(int totalAdvisors) {
                this.totalAdvisors = totalAdvisors;
                return this;
            }

            public ChainHealthStatusBuilder healthyAdvisors(int healthyAdvisors) {
                this.healthyAdvisors = healthyAdvisors;
                return this;
            }

            public ChainHealthStatusBuilder unhealthyAdvisors(int unhealthyAdvisors) {
                this.unhealthyAdvisors = unhealthyAdvisors;
                return this;
            }

            public ChainHealthStatus build() {
                ChainHealthStatus status = new ChainHealthStatus();
                status.setEnabled(this.enabled);
                status.setStatus(this.status);
                status.setTotalAdvisors(this.totalAdvisors);
                status.setHealthyAdvisors(this.healthyAdvisors);
                status.setUnhealthyAdvisors(this.unhealthyAdvisors);
                return status;
            }
        }
    }
}