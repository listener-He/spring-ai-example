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
     * 
     * <p>压缩历史对话以适应模型上下文限制，避免超出模型token限制。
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
     * 
     * <p>优化用户查询以提高检索准确性，通过语义理解和重写提升检索质量。
     * 
     * @return 配置好的重写查询转换器
     */
    @Bean
    public QueryTransformer rewriteQueryTransformer() {
        return RewriteQueryTransformer.builder()
            .chatClientBuilder(chatClientBuilder)
            .build();
    }

    /**
     * 多查询扩展器（提升召回率）
     * 
     * <p>通过生成多个相关查询来扩展原始查询，从而提高检索的召回率。
     * 
     * @return 配置好的多查询扩展器
     */
    @Bean
    public QueryExpander multiQueryExpander() {
        return MultiQueryExpander.builder()
            .chatClientBuilder(chatClientBuilder)
            .queryCount(3)  // 生成3个扩展查询
            .build();
    }

    /**
     * 文档合并器（整合检索结果）
     * 
     * <p>将来自不同来源或不同查询的检索结果进行合并和去重处理。
     * 
     * @return 配置好的文档合并器
     */
    @Bean
    public DocumentJoiner concatenationDocumentJoiner() {
        return new ConcatenationDocumentJoiner();
    }

    /**
     * 向量存储文档检索器（PostgreSQL向量存储）
     * 
     * <p>基于PostgreSQL向量存储的文档检索器，用于从向量数据库中检索相关文档。
     * 
     * @return 配置好的向量存储文档检索器
     */
    @Bean
    @Qualifier("pgVectorDocumentRetriever")
    public DocumentRetriever pgVectorDocumentRetriever() {
        return VectorStoreDocumentRetriever.builder()
            .vectorStore(pgVectorStore)
            .searchRequestSupplier(() -> SearchRequest.defaults()
                .withTopK(retrievalTopK)
                .withSimilarityThreshold(similarityThreshold)
                .withFilter(FilterExpressionBuilder.builder()
                    .eq("status", "published")
                    .build()))
            .build();
    }

    /**
     * 向量存储文档检索器（Elasticsearch向量存储）
     * 
     * <p>基于Elasticsearch向量存储的文档检索器，用于从向量数据库中检索相关文档。
     * 
     * @return 配置好的向量存储文档检索器
     */
    @Bean
    @Qualifier("elasticsearchDocumentRetriever")
    public DocumentRetriever elasticsearchDocumentRetriever() {
        return VectorStoreDocumentRetriever.builder()
            .vectorStore(elasticsearchVectorStore)
            .searchRequestSupplier(() -> SearchRequest.defaults()
                .withTopK(retrievalTopK)
                .withSimilarityThreshold(similarityThreshold))
            .build();
    }

}
