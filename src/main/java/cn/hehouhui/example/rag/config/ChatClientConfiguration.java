package cn.hehouhui.example.rag.config;

import cn.hehouhui.example.rag.service.ModelConfigService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

import java.util.List;

/**
 * ChatClient配置类
 * 集成ModelConfigService实现动态模型配置
 * 
 * @author HeHui
 * @date 2025-08-15
 */
@Configuration
public class ChatClientConfiguration {

    private static final Logger log = LoggerFactory.getLogger(ChatClientConfiguration.class);

    private final ChatModel chatModel;
    private final ModelConfigService modelConfigService;

    public ChatClientConfiguration(ChatModel chatModel, ModelConfigService modelConfigService) {
        this.chatModel = chatModel;
        this.modelConfigService = modelConfigService;
    }

    /**
     * 创建主要的ChatClient Bean，集成ModelConfigService
     */
    @Bean
    @Primary
    public ChatClient chatClient(List<CallAdvisor> advisors) {
        log.info("创建ChatClient，集成ModelConfigService动态配置");
        
        // 获取默认模型配置
        var defaultConfig = modelConfigService.getChatModelConfig(null).block();
        
        return ChatClient.builder(chatModel)
                .defaultOptions(OpenAiChatOptions.builder()
                        .model(defaultConfig.getModelName())
                        .temperature(defaultConfig.getTemperature())
                        .maxTokens(defaultConfig.getMaxTokens())
                        .topP(defaultConfig.getTopP())
                        .build())
                .defaultAdvisors(advisors.toArray(new CallAdvisor[0]))
                .build();
    }

    /**
     * 创建用于RAG场景的ChatClient，优化配置
     */
    @Bean
    @Qualifier("ragChatClient")
    public ChatClient ragChatClient(List<CallAdvisor> advisors) {
        log.info("创建RAG专用ChatClient");
        
        // 获取分析型模型配置（适合RAG场景）
        var ragConfig = modelConfigService.getRecommendedConfig(
                ModelConfigService.ModelType.CHAT, "analytical").block();
        
        return ChatClient.builder(chatModel)
                .defaultOptions(OpenAiChatOptions.builder()
                        .model(ragConfig.getModelName())
                        .temperature(ragConfig.getTemperature())
                        .maxTokens(ragConfig.getMaxTokens())
                        .topP(ragConfig.getTopP())
                        .build())
                .defaultAdvisors(advisors.toArray(new CallAdvisor[0]))
                .build();
    }

    /**
     * 创建用于创意场景的ChatClient
     */
    @Bean
    @Qualifier("creativeChatClient")
    public ChatClient creativeChatClient(List<CallAdvisor> advisors) {
        log.info("创建创意场景ChatClient");
        
        // 获取创意型模型配置
        var creativeConfig = modelConfigService.getRecommendedConfig(
                ModelConfigService.ModelType.CHAT, "creative").block();
        
        return ChatClient.builder(chatModel)
                .defaultOptions(OpenAiChatOptions.builder()
                        .model(creativeConfig.getModelName())
                        .temperature(creativeConfig.getTemperature())
                        .maxTokens(creativeConfig.getMaxTokens())
                        .topP(creativeConfig.getTopP())
                        .build())
                .defaultAdvisors(advisors.toArray(new CallAdvisor[0]))
                .build();
    }

    /**
     * 创建动态配置的ChatClient工厂方法
     */
    @Bean
    public ChatClientFactory chatClientFactory(List<CallAdvisor> advisors) {
        return new ChatClientFactory(chatModel, modelConfigService, advisors);
    }

    /**
     * ChatClient工厂类，支持动态创建不同配置的ChatClient
     */
    public static class ChatClientFactory {
        private final ChatModel chatModel;
        private final ModelConfigService modelConfigService;
        private final List<CallAdvisor> advisors;

        public ChatClientFactory(ChatModel chatModel, ModelConfigService modelConfigService, List<CallAdvisor> advisors) {
            this.chatModel = chatModel;
            this.modelConfigService = modelConfigService;
            this.advisors = advisors;
        }

        /**
         * 根据模型名称创建ChatClient
         */
        public ChatClient createChatClient(String modelName) {
            var config = modelConfigService.getChatModelConfig(modelName).block();
            
            return ChatClient.builder(chatModel)
                    .defaultOptions(OpenAiChatOptions.builder()
                            .model(config.getModelName())
                            .temperature(config.getTemperature())
                            .maxTokens(config.getMaxTokens())
                            .topP(config.getTopP())
                            .build())
                    .defaultAdvisors(advisors.toArray(new CallAdvisor[0]))
                    .build();
        }

        /**
         * 根据使用场景创建ChatClient
         */
        public ChatClient createChatClientForUseCase(String useCase) {
            var config = modelConfigService.getRecommendedConfig(
                    ModelConfigService.ModelType.CHAT, useCase).block();
            
            return ChatClient.builder(chatModel)
                    .defaultOptions(OpenAiChatOptions.builder()
                            .model(config.getModelName())
                            .temperature(config.getTemperature())
                            .maxTokens(config.getMaxTokens())
                            .topP(config.getTopP())
                            .build())
                    .defaultAdvisors(advisors.toArray(new CallAdvisor[0]))
                    .build();
        }

        /**
         * 使用自定义配置创建ChatClient
         */
        public ChatClient createChatClientWithConfig(ModelConfigService.ModelConfiguration config) {
            return ChatClient.builder(chatModel)
                    .defaultOptions(OpenAiChatOptions.builder()
                            .model(config.getModelName())
                            .temperature(config.getTemperature())
                            .maxTokens(config.getMaxTokens())
                            .topP(config.getTopP())
                            .build())
                    .defaultAdvisors(advisors.toArray(new CallAdvisor[0]))
                    .build();
        }
    }
}