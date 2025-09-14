package cn.hehouhui.example.rag.context.persistence;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * 上下文持久化配置
 * 根据不同类型上下文数据的特性配置相应的存储策略
 * 
 * @author HeHui
 * @date 2025-01-15
 */
@Configuration
@ConfigurationProperties(prefix = "rag.context.persistence")
public class PersistenceConfiguration {
    
    /**
     * 工作记忆配置 - 使用Redis缓存
     * 特点：高频访问、短期存储、快速读写
     */
    private WorkingMemoryConfig workingMemory = new WorkingMemoryConfig();
    
    /**
     * 语义记忆配置 - 使用向量数据库
     * 特点：向量检索、语义相似性、知识图谱
     */
    private SemanticMemoryConfig semanticMemory = new SemanticMemoryConfig();
    
    /**
     * 情节记忆配置 - 使用PostgreSQL关系型数据库
     * 特点：结构化存储、时序查询、事务一致性、JSONB支持
     */
    private EpisodicMemoryConfig episodicMemory = new EpisodicMemoryConfig();
    
    /**
     * 用户画像配置 - 使用MongoDB文档数据库
     * 特点：灵活schema、JSON存储、快速更新
     */
    private UserProfileConfig userProfile = new UserProfileConfig();
    
    // Getters and Setters
    public WorkingMemoryConfig getWorkingMemory() { return workingMemory; }
    public void setWorkingMemory(WorkingMemoryConfig workingMemory) { this.workingMemory = workingMemory; }
    
    public SemanticMemoryConfig getSemanticMemory() { return semanticMemory; }
    public void setSemanticMemory(SemanticMemoryConfig semanticMemory) { this.semanticMemory = semanticMemory; }
    
    public EpisodicMemoryConfig getEpisodicMemory() { return episodicMemory; }
    public void setEpisodicMemory(EpisodicMemoryConfig episodicMemory) { this.episodicMemory = episodicMemory; }
    
    public UserProfileConfig getUserProfile() { return userProfile; }
    public void setUserProfile(UserProfileConfig userProfile) { this.userProfile = userProfile; }
    
    /**
     * 工作记忆存储配置
     */
    public static class WorkingMemoryConfig {
        private String type = "redis"; // redis, memory
        private String host = "localhost";
        private int port = 6379;
        private String password;
        private int database = 0;
        private int ttlSeconds = 3600; // 1小时过期
        private int maxSize = 1000; // 最大缓存条目数
        private String keyPrefix = "rag:working:";
        
        // Getters and Setters
        public String getType() { return type; }
        public void setType(String type) { this.type = type; }
        public String getHost() { return host; }
        public void setHost(String host) { this.host = host; }
        public int getPort() { return port; }
        public void setPort(int port) { this.port = port; }
        public String getPassword() { return password; }
        public void setPassword(String password) { this.password = password; }
        public int getDatabase() { return database; }
        public void setDatabase(int database) { this.database = database; }
        public int getTtlSeconds() { return ttlSeconds; }
        public void setTtlSeconds(int ttlSeconds) { this.ttlSeconds = ttlSeconds; }
        public int getMaxSize() { return maxSize; }
        public void setMaxSize(int maxSize) { this.maxSize = maxSize; }
        public String getKeyPrefix() { return keyPrefix; }
        public void setKeyPrefix(String keyPrefix) { this.keyPrefix = keyPrefix; }
    }
    
    /**
     * 语义记忆存储配置
     */
    public static class SemanticMemoryConfig {
        private String type = "chroma"; // chroma, pinecone, weaviate, elasticsearch
        private String host = "localhost";
        private int port = 8000;
        private String apiKey;
        private String collectionName = "semantic_memory";
        private int dimension = 1536; // OpenAI embedding维度
        private String distanceMetric = "cosine"; // cosine, euclidean, dot
        private double similarityThreshold = 0.8;
        private int maxResults = 50;
        
        // Getters and Setters
        public String getType() { return type; }
        public void setType(String type) { this.type = type; }
        public String getHost() { return host; }
        public void setHost(String host) { this.host = host; }
        public int getPort() { return port; }
        public void setPort(int port) { this.port = port; }
        public String getApiKey() { return apiKey; }
        public void setApiKey(String apiKey) { this.apiKey = apiKey; }
        public String getCollectionName() { return collectionName; }
        public void setCollectionName(String collectionName) { this.collectionName = collectionName; }
        public int getDimension() { return dimension; }
        public void setDimension(int dimension) { this.dimension = dimension; }
        public String getDistanceMetric() { return distanceMetric; }
        public void setDistanceMetric(String distanceMetric) { this.distanceMetric = distanceMetric; }
        public double getSimilarityThreshold() { return similarityThreshold; }
        public void setSimilarityThreshold(double similarityThreshold) { this.similarityThreshold = similarityThreshold; }
        public int getMaxResults() { return maxResults; }
        public void setMaxResults(int maxResults) { this.maxResults = maxResults; }
    }
    
    /**
     * 情节记忆存储配置
     */
    public static class EpisodicMemoryConfig {
        private String type = "postgresql"; // mysql, postgresql, h2
        private String url = "jdbc:postgresql://localhost:5432/rag_context";
        private String username = "postgres";
        private String password;
        private String driverClassName = "org.postgresql.Driver";
        private int maxPoolSize = 20;
        private int minPoolSize = 5;
        private int connectionTimeout = 30000;
        private String tablePrefix = "episodic_";
        private boolean enablePartitioning = true; // 按时间分区
        private int retentionDays = 90; // 数据保留天数
        
        // Getters and Setters
        public String getType() { return type; }
        public void setType(String type) { this.type = type; }
        public String getUrl() { return url; }
        public void setUrl(String url) { this.url = url; }
        public String getUsername() { return username; }
        public void setUsername(String username) { this.username = username; }
        public String getPassword() { return password; }
        public void setPassword(String password) { this.password = password; }
        public String getDriverClassName() { return driverClassName; }
        public void setDriverClassName(String driverClassName) { this.driverClassName = driverClassName; }
        public int getMaxPoolSize() { return maxPoolSize; }
        public void setMaxPoolSize(int maxPoolSize) { this.maxPoolSize = maxPoolSize; }
        public int getMinPoolSize() { return minPoolSize; }
        public void setMinPoolSize(int minPoolSize) { this.minPoolSize = minPoolSize; }
        public int getConnectionTimeout() { return connectionTimeout; }
        public void setConnectionTimeout(int connectionTimeout) { this.connectionTimeout = connectionTimeout; }
        public String getTablePrefix() { return tablePrefix; }
        public void setTablePrefix(String tablePrefix) { this.tablePrefix = tablePrefix; }
        public boolean isEnablePartitioning() { return enablePartitioning; }
        public void setEnablePartitioning(boolean enablePartitioning) { this.enablePartitioning = enablePartitioning; }
        public int getRetentionDays() { return retentionDays; }
        public void setRetentionDays(int retentionDays) { this.retentionDays = retentionDays; }
    }
    
    /**
     * 用户画像存储配置
     */
    public static class UserProfileConfig {
        private String type = "mongodb"; // mongodb, elasticsearch
        private String host = "localhost";
        private int port = 27017;
        private String database = "rag_context";
        private String collection = "user_profiles";
        private String username;
        private String password;
        private String authDatabase = "admin";
        private int maxPoolSize = 100;
        private int minPoolSize = 10;
        private boolean enableSharding = false;
        
        // Getters and Setters
        public String getType() { return type; }
        public void setType(String type) { this.type = type; }
        public String getHost() { return host; }
        public void setHost(String host) { this.host = host; }
        public int getPort() { return port; }
        public void setPort(int port) { this.port = port; }
        public String getDatabase() { return database; }
        public void setDatabase(String database) { this.database = database; }
        public String getCollection() { return collection; }
        public void setCollection(String collection) { this.collection = collection; }
        public String getUsername() { return username; }
        public void setUsername(String username) { this.username = username; }
        public String getPassword() { return password; }
        public void setPassword(String password) { this.password = password; }
        public String getAuthDatabase() { return authDatabase; }
        public void setAuthDatabase(String authDatabase) { this.authDatabase = authDatabase; }
        public int getMaxPoolSize() { return maxPoolSize; }
        public void setMaxPoolSize(int maxPoolSize) { this.maxPoolSize = maxPoolSize; }
        public int getMinPoolSize() { return minPoolSize; }
        public void setMinPoolSize(int minPoolSize) { this.minPoolSize = minPoolSize; }
        public boolean isEnableSharding() { return enableSharding; }
        public void setEnableSharding(boolean enableSharding) { this.enableSharding = enableSharding; }
    }
}