package cn.hehouhui.example.rag;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.annotation.EnableAsync;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * RAG 应用启动类
 * 初始化 Spring 上下文并配置核心组件
 * @author HeHui
 * @date 2025-08-15 11:26
 */
@SpringBootApplication
@EnableAsync  // 启用异步任务（支持 MultiQueryExpander 并行扩展）
public class RagApplication {

    public static void main(String[] args) {
        SpringApplication.run(RagApplication.class, args);
    }

    /**
     * 自定义线程池（优化并行检索性能）主要是管理和控制并发
     * 使用虚拟线程提高并发处理能力
     *
     * @return 配置好的线程池
     */
    @Bean(name = "ragExecutor")
    public ExecutorService ragExecutor() {
        // 核心数 = CPU核心数 * 1024（我都虚拟线程了管你个勾八）
        int coreCount = Runtime.getRuntime().availableProcessors() * 1024;
        return Executors.newFixedThreadPool(
            coreCount,
            // 线程命名：便于日志追踪
            Thread.ofVirtual().name("rag-", 0).factory()
        );
    }
}
