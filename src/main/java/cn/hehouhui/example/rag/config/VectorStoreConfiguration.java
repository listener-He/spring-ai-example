package cn.hehouhui.example.rag.config;

import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.elasticsearch.ElasticsearchVectorStore;
import org.springframework.ai.vectorstore.elasticsearch.ElasticsearchVectorStoreOptions;
import org.springframework.ai.vectorstore.elasticsearch.SimilarityFunction;
import org.springframework.ai.vectorstore.pgvector.PgVectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;

/**
 * 向量存储配置类
 * 配置 PostgreSQL 和 Elasticsearch 多源向量存储
 *
 * @author HeHui
 * @date 2025-08-15 11:34
 */
@Configuration
public class VectorStoreConfiguration {

    /**
     * 配置 PostgreSQL 向量存储
     *
     * @param dataSource     数据源
     * @param embeddingModel 嵌入模型
     * @param tableName      向量表名
     *
     * @return PgVectorStore 实例
     */
    @Bean
    public VectorStore pgVectorStore(
        DataSource dataSource,
        EmbeddingModel embeddingModel,
        @Value("${spring.ai.vectorstore.pgvector.table-name:documents}") String tableName) {
        JdbcTemplate jdbcTemplate = new JdbcTemplate(dataSource);
        return PgVectorStore.builder(jdbcTemplate, embeddingModel)
            .dimensions(1536) // OpenAI嵌入维度
            .distanceType(PgVectorStore.PgDistanceType.COSINE_DISTANCE)
            .indexType(PgVectorStore.PgIndexType.HNSW)
            .vectorTableName(tableName)
            .build();
    }

    /**
     * 配置 Elasticsearch 客户端
     *
     * @param uris     Elasticsearch URI
     * @param username 用户名
     * @param password 密码
     *
     * @return Elasticsearch RestClient 实例
     */
    @Bean
    public org.elasticsearch.client.RestClient elasticsearchRestClient(
        @Value("${spring.elasticsearch.uris:localhost:9200}") String uris,
        @Value("${spring.elasticsearch.username:}") String username,
        @Value("${spring.elasticsearch.password:}") String password) {
        org.elasticsearch.client.RestClientBuilder builder =
            org.elasticsearch.client.RestClient.builder(org.apache.http.HttpHost.create(uris));

        if (!username.isEmpty() && !password.isEmpty()) {
            org.apache.http.Header[] defaultHeaders = new org.apache.http.Header[] {
                new org.apache.http.message.BasicHeader("Authorization",
                    "Basic " + java.util.Base64.getEncoder().encodeToString((username + ":" + password).getBytes()))
            };
            builder.setDefaultHeaders(defaultHeaders);
        }

        return builder.build();
    }

    /**
     * 配置 Elasticsearch 向量存储
     *
     * @param restClient     Elasticsearch RestClient
     * @param embeddingModel 嵌入模型
     * @param indexName      索引名称
     *
     * @return ElasticsearchVectorStore 实例
     */
    @Bean
    public VectorStore elasticsearchVectorStore(
        org.elasticsearch.client.RestClient restClient,
        EmbeddingModel embeddingModel,
        @Value("${spring.ai.vectorstore.elasticsearch.index-name:spring-ai-document-index}") String indexName) {
        ElasticsearchVectorStoreOptions storeOptions = new ElasticsearchVectorStoreOptions();
        storeOptions.setIndexName(indexName);
        storeOptions.setDimensions(1536); // OpenAI嵌入维度
        storeOptions.setSimilarity(SimilarityFunction.cosine);
        return ElasticsearchVectorStore.builder(restClient, embeddingModel)
            .initializeSchema(true)
            .options(storeOptions)
            .build();
    }
}
