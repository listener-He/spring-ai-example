package cn.hehouhui.example.rag.config;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.rag.preretrieval.query.expansion.MultiQueryExpander;
import org.springframework.ai.rag.preretrieval.query.expansion.QueryExpander;
import org.springframework.ai.rag.preretrieval.query.transformation.CompressionQueryTransformer;
import org.springframework.ai.rag.preretrieval.query.transformation.QueryTransformer;
import org.springframework.ai.rag.preretrieval.query.transformation.RewriteQueryTransformer;
import org.springframework.ai.rag.retrieval.join.ConcatenationDocumentJoiner;
import org.springframework.ai.rag.retrieval.join.DocumentJoiner;
import org.springframework.ai.rag.retrieval.search.DocumentRetriever;
import org.springframework.ai.rag.retrieval.search.VectorStoreDocumentRetriever;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.Filter;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.ExecutorService;
import java.util.function.Supplier;

/**
 * RAG 流水线配置类
 *
 * @author HeHui
 * @date 2025-08-15 11:46
 */
@Configuration
public class RagPipelineConfiguration {

    private final VectorStore pgVectorStore;
    private final VectorStore elasticsearchVectorStore;
    private final ChatClient.Builder chatClientBuilder;

    public RagPipelineConfiguration(@Qualifier("pgVectorStore") VectorStore pgVectorStore, @Qualifier("elasticsearchVectorStore") VectorStore elasticsearchVectorStore, ChatClient.Builder chatClientBuilder) {
        this.pgVectorStore = pgVectorStore;
        this.elasticsearchVectorStore = elasticsearchVectorStore;
        this.chatClientBuilder = chatClientBuilder;
    }

    /**
     * 压缩查询转换器（多轮对话场景）
     * 压缩历史对话以适应模型上下文限制
     *
     * @return 配置好的压缩查询转换器
     */
    @Bean
    public QueryTransformer compressionQueryTransformer() {
        return CompressionQueryTransformer.builder()
            .chatClientBuilder(chatClientBuilder)
//            .maxHistoryTokens(500)  // 压缩后最大 token 数
//            .enableFallback(true)  // 压缩失败时使用原始历史
            .build();
    }

    /**
     * 重写查询转换器（优化查询精度）
     * 优化用户查询以提高检索准确性
     *
     * @return 配置好的重写查询转换器
     */
    @Bean
    public QueryTransformer rewriteQueryTransformer() {
        return RewriteQueryTransformer.builder()
            .chatClientBuilder(chatClientBuilder)
//            .preserveHistory(true)  // 保留压缩后的历史
            .build();
    }

    /**
     * 多查询扩展器（提升召回率）
     * 生成多个查询变体以提高文档召回率
     *
     * @return 配置好的多查询扩展器
     */
    @Bean
    public QueryExpander multiQueryExpander() {
        return MultiQueryExpander.builder()
            .chatClientBuilder(chatClientBuilder)
            .numberOfQueries(3)  // 生成 3 个变体查询
            .includeOriginal(false)  // 不包含原始查询
//            .temperature(0.5)  // 降低随机性
//            .timeout(Duration.ofSeconds(3))  // 扩展超时时间
//            .executor(ragExecutor)  // 并行执行查询扩展
            .build();
    }

    /**
     * PostgreSQL 文档检索器
     *
     * @return 配置好的 PG 向量存储检索器
     */
    @Bean
    public DocumentRetriever pgVectorDocumentRetriever() {
        // 创建一个动态过滤表达式，可以根据运行时条件进行过滤
        Supplier<Filter.Expression> dynamicFilter = () -> {
            // 在生产环境中，这里可以根据用户角色、时间、或其他上下文信息构建过滤条件
            // 示例：只检索特定类型的文档
            FilterExpressionBuilder builder = new FilterExpressionBuilder();
            return builder.and(
                builder.eq("status", "published"),
                builder.gte("version", "1.0")
            ).build();
        };

        return VectorStoreDocumentRetriever.builder()
            .vectorStore(pgVectorStore)
            .topK(5)  // 召回 top5 文档
            .similarityThreshold(0.7)  // 相似度阈值
            .filterExpression(dynamicFilter) // 使用动态过滤表达式
            .build();
    }

    /**
     * Elasticsearch 文档检索器
     *
     * @return 配置好的 ES 向量存储检索器
     */
    @Bean
    public DocumentRetriever elasticsearchDocumentRetriever() {
        // 使用 Filter.Expression 构建过滤条件
        FilterExpressionBuilder builder = new FilterExpressionBuilder();
        Filter.Expression expression = builder.and(
            builder.in("source_type", "user_manual", "technical_document"),
            builder.and(builder.eq("visibility", "public"),
                builder.gte("created_date", "2024-01-01"))
        ).build();
        return VectorStoreDocumentRetriever.builder()
            .vectorStore(elasticsearchVectorStore)
            .filterExpression(expression)
            .topK(5)  // 召回 top5 文档
            .similarityThreshold(0.7)  // 相似度阈值
            .build();
    }

    /**
     * 多源文档检索器
     * 组合 PG 和 ES 检索器进行多源检索
     *
     * @return 配置好的多源检索器
     */
    // @Bean
    public DocumentRetriever multiSourceDocumentRetriever() {
        // MultiRetrieverDocumentRetriever使用@Component注解自动注册
        // 这里不需要手动创建Bean，Spring会自动注入List<VectorStore>和DocumentCompressor
        return null; // 让Spring自动处理依赖注入
    }

    /**
     * 文档合并器（去重与排序）
     * 合并多个检索器的结果并去重
     *
     * @return 配置好的文档合并器
     */
    @Bean
    public DocumentJoiner concatenationDocumentJoiner() {
        return new ConcatenationDocumentJoiner();
//        return ConcatenationDocumentJoiner.builder()
//            .deduplicationStrategy(DeduplicationStrategy.SEMANTIC_SIMILARITY)  // 语义去重
//            .similarityThreshold(0.9)  // 语义去重阈值
//            .topK(3)  // 合并后保留 top3 文档
//            .build();
    }
}
