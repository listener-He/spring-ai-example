package cn.hehouhui.example.rag.config;

import cn.hehouhui.example.rag.service.RagCacheService;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.jsontype.impl.LaissezFaireSubTypeValidator;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.ReactiveRedisConnectionFactory;
import org.springframework.data.redis.core.ReactiveRedisTemplate;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.serializer.GenericJackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext;
import org.springframework.data.redis.serializer.StringRedisSerializer;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

/**
 * 缓存配置类
 * 配置Redis缓存以提高RAG系统性能
 * 
 * @author HeHui
 * @date 2025-08-15
 */
@Configuration
@EnableCaching
public class CacheConfiguration {

    @Value("${spring.cache.redis.time-to-live:PT30M}")
    private Duration defaultTtl;

    @Value("${spring.cache.redis.key-prefix:rag:}")
    private String keyPrefix;

    /**
     * 配置Redis序列化的ObjectMapper
     */
    @Bean
    public ObjectMapper cacheObjectMapper() {
        ObjectMapper mapper = new ObjectMapper();
        mapper.registerModule(new JavaTimeModule());
        mapper.activateDefaultTyping(
                LaissezFaireSubTypeValidator.instance,
                ObjectMapper.DefaultTyping.NON_FINAL,
                JsonTypeInfo.As.PROPERTY
        );
        return mapper;
    }

    /**
     * 配置Redis序列化器
     */
    @Bean
    public GenericJackson2JsonRedisSerializer jsonRedisSerializer(ObjectMapper cacheObjectMapper) {
        return new GenericJackson2JsonRedisSerializer(cacheObjectMapper);
    }

    /**
     * 配置RedisTemplate
     */
    @Bean
    public RedisTemplate<String, Object> redisTemplate(RedisConnectionFactory connectionFactory,
                                                       GenericJackson2JsonRedisSerializer jsonRedisSerializer) {
        RedisTemplate<String, Object> template = new RedisTemplate<>();
        template.setConnectionFactory(connectionFactory);
        
        // 设置key序列化器
        template.setKeySerializer(new StringRedisSerializer());
        template.setHashKeySerializer(new StringRedisSerializer());
        
        // 设置value序列化器
        template.setValueSerializer(jsonRedisSerializer);
        template.setHashValueSerializer(jsonRedisSerializer);
        
        template.afterPropertiesSet();
        return template;
    }

    /**
     * 配置ReactiveRedisTemplate（用于响应式操作）
     */
    @Bean
    public ReactiveRedisTemplate<String, Object> reactiveRedisTemplate(ReactiveRedisConnectionFactory connectionFactory,
                                                                       GenericJackson2JsonRedisSerializer jsonRedisSerializer) {
        RedisSerializationContext<String, Object> serializationContext = RedisSerializationContext
                .<String, Object>newSerializationContext(new StringRedisSerializer())
                .value(jsonRedisSerializer)
                .hashKey(new StringRedisSerializer())
                .hashValue(jsonRedisSerializer)
                .build();
        
        return new ReactiveRedisTemplate<>(connectionFactory, serializationContext);
    }

    /**
     * 配置缓存管理器
     */
    @Bean
    public CacheManager cacheManager(RedisConnectionFactory connectionFactory,
                                   GenericJackson2JsonRedisSerializer jsonRedisSerializer) {
        // 默认缓存配置
        RedisCacheConfiguration defaultConfig = RedisCacheConfiguration.defaultCacheConfig()
                .entryTtl(defaultTtl)
                .computePrefixWith(cacheName -> keyPrefix + cacheName + ":")
                .serializeKeysWith(RedisSerializationContext.SerializationPair.fromSerializer(new StringRedisSerializer()))
                .serializeValuesWith(RedisSerializationContext.SerializationPair.fromSerializer(jsonRedisSerializer))
                .disableCachingNullValues();

        // 特定缓存配置
        Map<String, RedisCacheConfiguration> cacheConfigurations = new HashMap<>();
        
        // 向量搜索结果缓存（较短TTL，因为数据可能更新）
        cacheConfigurations.put("vectorSearch", defaultConfig.entryTtl(Duration.ofMinutes(10)));
        
        // 查询扩展结果缓存（中等TTL）
        cacheConfigurations.put("queryExpansion", defaultConfig.entryTtl(Duration.ofMinutes(30)));
        
        // 文档内容缓存（较长TTL）
        cacheConfigurations.put("documentContent", defaultConfig.entryTtl(Duration.ofHours(2)));
        
        // 会话记忆缓存（长TTL）
        cacheConfigurations.put("chatMemory", defaultConfig.entryTtl(Duration.ofHours(24)));
        
        // 模型响应缓存（中等TTL）
        cacheConfigurations.put("modelResponse", defaultConfig.entryTtl(Duration.ofMinutes(60)));

        return RedisCacheManager.builder(connectionFactory)
                .cacheDefaults(defaultConfig)
                .withInitialCacheConfigurations(cacheConfigurations)
                .build();
    }

    /**
     * RAG缓存服务
     */
    @Bean
    public RagCacheService ragCacheService(RedisTemplate<String, Object> redisTemplate,
                                           ReactiveRedisTemplate<String, Object> reactiveRedisTemplate) {
        return new RagCacheService(redisTemplate, reactiveRedisTemplate);
    }


}