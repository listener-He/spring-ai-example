package cn.hehouhui.example.rag.config;

import cn.hehouhui.example.rag.advisor.ChatMemoryAdvisor;
import cn.hehouhui.example.rag.advisor.FirstConversationAdvisor;
import cn.hehouhui.example.rag.advisor.MultiTurnConversationAdvisor;
import cn.hehouhui.example.rag.memory.ElasticsearchChatMemoryProvider;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/**
 * Advisors配置类
 * 配置各种自定义的Advisor组件
 * 
 * @author HeHui
 * @date 2025-08-15
 */
@Configuration
public class AdvisorConfiguration {

    /**
     * 检索结果数量配置项
     * 
     * <p>配置在检索阶段返回的最相关文档数量。
     * 默认值为5，可通过配置项 rag.advisor.retrieval.top-k 进行调整。
     */
    @Value("${rag.advisor.retrieval.top-k:5}")
    private int retrievalTopK;

    /**
     * 相似度阈值配置项
     * 
     * <p>配置文档检索时的相似度阈值，低于该阈值的文档将被过滤掉。
     * 默认值为0.7，可通过配置项 rag.advisor.retrieval.similarity-threshold 进行调整。
     */
    @Value("${rag.advisor.retrieval.similarity-threshold:0.7}")
    private double similarityThreshold;

    /**
     * 最大记忆token数配置项
     * 
     * <p>配置聊天记忆中允许的最大token数量，用于控制上下文长度。
     * 默认值为4000，可通过配置项 rag.advisor.memory.max-tokens 进行调整。
     */
    @Value("${rag.advisor.memory.max-tokens:4000}")
    private int maxMemoryTokens;

    /**
     * 配置会话记忆Advisor
     * 
     * <p>创建并配置ChatMemoryAdvisor实例，用于管理对话上下文记忆。
     * 
     * @param memoryProvider Elasticsearch聊天记忆提供者
     * @return 配置好的ChatMemoryAdvisor实例
     */
    @Bean
    public ChatMemoryAdvisor chatMemoryAdvisor(ElasticsearchChatMemoryProvider memoryProvider, EmbeddingModel embeddingModel) {
        return new ChatMemoryAdvisor(memoryProvider, embeddingModel);
    }

    /**
     * 配置首次对话Advisor
     * 
     * <p>创建并配置FirstConversationAdvisor实例，用于处理用户首次对话的场景。
     * 
     * @param memoryProvider Elasticsearch聊天记忆提供者
     * @return 配置好的FirstConversationAdvisor实例
     */
    @Bean
    public FirstConversationAdvisor firstConversationAdvisor(
            ElasticsearchChatMemoryProvider memoryProvider) {
        return new FirstConversationAdvisor(memoryProvider);
    }

    /**
     * 配置多轮对话Advisor
     * 
     * <p>创建并配置MultiTurnConversationAdvisor实例，用于处理多轮对话场景。
     * 
     * @param memoryProvider Elasticsearch聊天记忆提供者
     * @return 配置好的MultiTurnConversationAdvisor实例
     */
    @Bean
    public MultiTurnConversationAdvisor multiTurnConversationAdvisor(
            ElasticsearchChatMemoryProvider memoryProvider) {
        return new MultiTurnConversationAdvisor(memoryProvider);
    }

    // 向量存储检索Advisor在Spring AI 1.0.1中需要通过ChatClient配置
    // 暂时移除此Bean配置，在ChatClient中直接使用

    /**
     * 配置简单日志Advisor
     */
    @Bean
    public org.springframework.ai.chat.client.advisor.SimpleLoggerAdvisor simpleLoggerAdvisor() {
        return new org.springframework.ai.chat.client.advisor.SimpleLoggerAdvisor();
    }

    // Advisor链管理器在Spring AI 1.0.1中通过ChatClient直接管理，不需要单独的Bean

    // AdvisorChainFactory is no longer needed in Spring AI 1.0.1
    // Advisors are now managed directly through the ChatClient API

    /**
     * 配置上下文窗口Advisor（处理长文本截断）
     */
    @Bean
    public CallAdvisor contextWindowAdvisor(
            @Value("${rag.advisor.context.max-tokens:8000}") int maxContextTokens) {
        return new CallAdvisor() {
            @Override
            public ChatClientResponse adviseCall(ChatClientRequest request, CallAdvisorChain chain) {
                // 检查并截断过长的上下文
                var prompt = request.prompt();
                var userMessage = prompt.getUserMessage();
                if (userMessage != null && userMessage.getText().length() > maxContextTokens * 4) {
                    // 创建截断后的请求
                    String truncatedText = userMessage.getText().substring(0, maxContextTokens * 4 - 100) + "...";
                    var newPrompt = prompt.augmentUserMessage(msg -> msg.mutate().text(truncatedText).build());
                    var newRequest = ChatClientRequest.builder()
                            .prompt(newPrompt)
                            .context(request.context())
                            .build();
                    return chain.nextCall(newRequest);
                }
                return chain.nextCall(request);
            }

            @Override
            public String getName() {
                return "ContextWindowAdvisor";
            }

            @Override
            public int getOrder() {
                return 100; // 较高优先级，早期执行
            }
        };
    }

    /**
     * 配置安全过滤Advisor（内容安全检查）
     */
    @Bean
    public CallAdvisor securityFilterAdvisor() {
        return new CallAdvisor() {
            private final List<String> blockedKeywords = List.of(
                    "password", "secret", "token", "key", "credential"
            );

            @Override
            public ChatClientResponse adviseCall(ChatClientRequest request, CallAdvisorChain chain) {
                var prompt = request.prompt();
                var userMessage = prompt.getUserMessage();
                if (userMessage != null) {
                    String lowerText = userMessage.getText().toLowerCase();
                    for (String keyword : blockedKeywords) {
                        if (lowerText.contains(keyword)) {
                            // 记录安全警告并添加到上下文
                            var newContext = new java.util.HashMap<>(request.context());
                            newContext.put("security_warning", "Potentially sensitive content detected");
                            var newRequest = ChatClientRequest.builder()
                                    .prompt(prompt)
                                    .context(newContext)
                                    .build();
                            return chain.nextCall(newRequest);
                        }
                    }
                }
                return chain.nextCall(request);
            }

            @Override
            public String getName() {
                return "SecurityFilterAdvisor";
            }

            @Override
            public int getOrder() {
                return 50; // 中等优先级
            }
        };
    }
}