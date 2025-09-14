package cn.hehouhui.example.rag.advisor;

import cn.hehouhui.example.rag.memory.ElasticsearchChatMemoryProvider;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 首次对话Advisor
 * 处理用户首次对话的特殊逻辑，包括欢迎信息、用户画像建立等
 * 
 * @author HeHui
 * @date 2025-08-15
 */
@Component
public class FirstConversationAdvisor implements CallAdvisor, Ordered {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(FirstConversationAdvisor.class);
    
    private final ElasticsearchChatMemoryProvider memoryProvider;
    
    public FirstConversationAdvisor(ElasticsearchChatMemoryProvider memoryProvider) {
        this.memoryProvider = memoryProvider;
    }

    @Value("${rag.advisor.first-conversation.enabled:true}")
    private boolean enabled;

    @Value("${rag.advisor.first-conversation.order:50}")
    private int order;

    @Value("${rag.advisor.first-conversation.welcome-message:欢迎使用智能助手！我是您的AI助手，很高兴为您服务。}")
    private String welcomeMessage;

    @Value("${rag.advisor.first-conversation.system-prompt:您是一个专业、友好的AI助手。这是用户与您的首次对话，请以热情和专业的态度回应用户。}")
    private String firstConversationSystemPrompt;

    @Value("${rag.advisor.first-conversation.collect-user-info:true}")
    private boolean collectUserInfo;

    @Value("${rag.advisor.first-conversation.show-capabilities:true}")
    private boolean showCapabilities;

    private static final String CONVERSATION_ID_KEY = "conversationId";
    private static final String SESSION_ID_KEY = "sessionId";
    private static final String USER_ID_KEY = "userId";
    private static final String FIRST_CONVERSATION_KEY = "firstConversation";
    private static final String USER_PROFILE_KEY = "userProfile";

    @Override
    public ChatClientResponse adviseCall(ChatClientRequest request, CallAdvisorChain chain) {
        if (!enabled) {
            log.debug("首次对话Advisor已禁用，跳过处理");
            return chain.nextCall(request);
        }

        String conversationId = extractConversationId(request);
        if (!StringUtils.hasText(conversationId)) {
            log.debug("未找到会话ID，跳过首次对话处理");
            return chain.nextCall(request);
        }

        try {
            // 检查是否为首次对话
            boolean isFirstConversation = checkIfFirstConversation(conversationId);
            
            if (!isFirstConversation) {
                log.debug("非首次对话，跳过处理: conversationId={}", conversationId);
                return chain.nextCall(request);
            }

            log.info("检测到首次对话，开始处理: conversationId={}", conversationId);

            // 增强请求以支持首次对话
            ChatClientRequest enhancedRequest = enhanceRequestForFirstConversation(request, conversationId);
            
            // 执行下一个advisor
            ChatClientResponse response = chain.nextCall(enhancedRequest);
            
            // 增强响应以包含首次对话信息
            return enhanceResponseForFirstConversation(response, conversationId);
            
        } catch (Exception e) {
            log.error("首次对话处理失败: conversationId={}, error={}", 
                    conversationId, e.getMessage(), e);
            // 出错时继续执行，不影响主流程
            return chain.nextCall(request);
        }
    }

    @Override
    public String getName() {
        return "FirstConversationAdvisor";
    }

    @Override
    public int getOrder() {
        return order;
    }

    /**
     * 提取会话ID
     */
    private String extractConversationId(ChatClientRequest request) {
        Map<String, Object> context = request.context();
        
        // 优先使用conversationId
        String conversationId = (String) context.get(CONVERSATION_ID_KEY);
        if (StringUtils.hasText(conversationId)) {
            return conversationId;
        }
        
        // 其次使用sessionId
        String sessionId = (String) context.get(SESSION_ID_KEY);
        if (StringUtils.hasText(sessionId)) {
            return sessionId;
        }
        
        return null;
    }

    /**
     * 检查是否为首次对话
     */
    private boolean checkIfFirstConversation(String conversationId) {
        try {
            // 检查是否有历史记录
            boolean hasMemory = memoryProvider.hasMemory(conversationId);
            
            if (hasMemory) {
                // 获取记忆统计信息
                var memoryStats = memoryProvider.getMemoryStats(conversationId);
                boolean isFirst = memoryStats.getTotalMessages() == 0;
                
                log.debug("会话记忆检查: conversationId={}, hasMemory={}, totalMessages={}, isFirst={}", 
                        conversationId, hasMemory, memoryStats.getTotalMessages(), isFirst);
                
                return isFirst;
            }
            
            log.debug("会话无历史记录，判定为首次对话: conversationId={}", conversationId);
            return true;
            
        } catch (Exception e) {
            log.warn("检查首次对话状态失败，默认为非首次对话: conversationId={}, error={}", 
                    conversationId, e.getMessage());
            return false;
        }
    }

    /**
     * 为首次对话增强请求
     */
    private ChatClientRequest enhanceRequestForFirstConversation(ChatClientRequest originalRequest, String conversationId) {
        List<Message> enhancedMessages = new ArrayList<>();
        
        // 添加首次对话系统提示
        String systemPrompt = buildFirstConversationSystemPrompt(originalRequest, conversationId);
        enhancedMessages.add(new SystemMessage(systemPrompt));
        
        // 添加原始系统消息（如果存在且不重复）
        originalRequest.prompt().getInstructions().stream()
                .filter(msg -> msg instanceof SystemMessage)
                .filter(msg -> !msg.getText().equals(systemPrompt))
                .forEach(enhancedMessages::add);
        
        // 添加用户消息
        if (originalRequest.prompt().getUserMessage() != null) {
            enhancedMessages.add(originalRequest.prompt().getUserMessage());
        }

        // 创建增强的上下文
        Map<String, Object> enhancedContext = new HashMap<>(originalRequest.context());
        enhancedContext.put(FIRST_CONVERSATION_KEY, true);
        enhancedContext.put("firstConversationTimestamp", LocalDateTime.now());
        
        // 添加用户画像信息（如果启用）
        if (collectUserInfo) {
            UserProfile userProfile = extractUserProfile(originalRequest);
            enhancedContext.put(USER_PROFILE_KEY, userProfile);
        }

        // 创建新的Prompt
        var newPrompt = originalRequest.prompt().augmentUserMessage(msg -> msg);
        newPrompt = newPrompt.augmentSystemMessage(msg -> new SystemMessage(systemPrompt));

        return ChatClientRequest.builder()
                .prompt(newPrompt)
                .context(enhancedContext)
                .build();
    }

    /**
     * 构建首次对话系统提示
     */
    private String buildFirstConversationSystemPrompt(ChatClientRequest request, String conversationId) {
        StringBuilder promptBuilder = new StringBuilder();
        
        // 提取用户画像
        UserProfile userProfile = extractUserProfile(request);
        
        // 基础系统提示
        promptBuilder.append(firstConversationSystemPrompt);
        
        // 根据用户偏好语言调整系统提示
        if ("english".equals(userProfile.getPreferredLanguage())) {
            promptBuilder.append("\n\nPlease respond in English and use professional terminology appropriate for the user's domain.");
        } else if ("chinese".equals(userProfile.getPreferredLanguage())) {
            promptBuilder.append("\n\n请使用中文回复，并根据用户的专业领域使用合适的术语。");
        }
        
        // 根据用户领域调整语言风格
        String styleAdjustment = getStyleAdjustmentByDomain(userProfile.getDomain(), userProfile.getExperienceLevel());
        if (StringUtils.hasText(styleAdjustment)) {
            promptBuilder.append("\n\n").append(styleAdjustment);
        }
        
        // 添加时间信息
        String currentTime = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
        promptBuilder.append("\n\n当前时间: ").append(currentTime);
        
        // 添加会话信息
        promptBuilder.append("\n会话ID: ").append(conversationId);
        
        // 根据用户行业和使用场景定制能力展示
        if (showCapabilities) {
            String customizedCapabilities = getCustomizedCapabilities(userProfile.getIndustry(), userProfile.getUseCase());
            promptBuilder.append("\n\n").append(customizedCapabilities);
        }
        
        // 添加用户信息收集提示（如果启用）
        if (collectUserInfo) {
            promptBuilder.append("\n\n为了更好地为您服务，我会在对话过程中了解您的需求和偏好。");
        }
        
        // 根据用户画像定制欢迎信息
        String personalizedWelcome = getPersonalizedWelcome(userProfile);
        promptBuilder.append("\n\n").append(personalizedWelcome);
        
        return promptBuilder.toString();
    }

    /**
     * 提取用户画像信息
     */
    private UserProfile extractUserProfile(ChatClientRequest request) {
        Map<String, Object> context = request.context();
        String userId = (String) context.get(USER_ID_KEY);
        
        // 从用户消息中分析用户特征
        String userMessage = request.prompt().getUserMessage() != null ? 
            request.prompt().getUserMessage().getText() : null;
        UserProfile.UserProfileBuilder profileBuilder = UserProfile.builder()
                .userId(userId)
                .firstInteractionTime(LocalDateTime.now());
        
        // 简单的用户意图分析
        if (userMessage != null) {
            profileBuilder.initialQuery(userMessage);
            
            // 分析查询类型
            String queryType = analyzeQueryType(userMessage);
            profileBuilder.queryType(queryType);
            
            // 分析用户偏好语言
            String preferredLanguage = analyzePreferredLanguage(userMessage);
            profileBuilder.preferredLanguage(preferredLanguage);
            
            // 分析专业领域
            String domain = analyzeDomain(userMessage);
            profileBuilder.domain(domain);
            
            // 分析用户行业
            String industry = analyzeIndustry(userMessage);
            profileBuilder.industry(industry);
            
            // 分析使用场景
            String useCase = analyzeUseCase(userMessage);
            profileBuilder.useCase(useCase);
            
            // 提取高频实体
            List<String> entities = extractFrequentEntities(userMessage);
            profileBuilder.frequentEntities(entities);
            
            // 分析经验水平
            String experienceLevel = analyzeExperienceLevel(userMessage);
            profileBuilder.experienceLevel(experienceLevel);
            
            // 分析兴趣领域
            List<String> interests = analyzeInterests(userMessage);
            profileBuilder.interests(interests);
        }
        
        return profileBuilder.build();
    }

    /**
     * 分析查询类型
     */
    /**
     * 升级版意图识别方法，支持复合意图识别
     */
    private String analyzeQueryType(String query) {
        if (query == null) return "unknown";
        
        List<String> detectedIntents = detectMultipleIntents(query);
        
        // 如果检测到多个意图，返回复合意图
        if (detectedIntents.size() > 1) {
            return String.join("+", detectedIntents);
        } else if (detectedIntents.size() == 1) {
            return detectedIntents.get(0);
        } else {
            return "general";
        }
    }
    
    /**
     * 检测查询中的多个意图
     */
    private List<String> detectMultipleIntents(String query) {
        List<String> intents = new ArrayList<>();
        String lowerQuery = query.toLowerCase();
        
        // 问题意图检测
        if (containsQuestionPatterns(lowerQuery)) {
            intents.add("question");
        }
        
        // 请求意图检测
        if (containsRequestPatterns(lowerQuery)) {
            intents.add("request");
        }
        
        // 分析意图检测
        if (containsAnalysisPatterns(lowerQuery)) {
            intents.add("analysis");
        }
        
        // 搜索意图检测
        if (containsSearchPatterns(lowerQuery)) {
            intents.add("search");
        }
        
        // 比较意图检测
        if (containsComparisonPatterns(lowerQuery)) {
            intents.add("comparison");
        }
        
        // 解释意图检测
        if (containsExplanationPatterns(lowerQuery)) {
            intents.add("explanation");
        }
        
        // 创建意图检测
        if (containsCreationPatterns(lowerQuery)) {
            intents.add("creation");
        }
        
        return intents;
    }
    
    /**
     * 检测问题模式
     */
    private boolean containsQuestionPatterns(String query) {
        String[] questionPatterns = {
            "什么", "为什么", "怎么", "如何", "哪个", "哪些", "多少", "何时", "何地",
            "what", "why", "how", "which", "when", "where", "who", "whose",
            "是否", "能否", "可以吗", "?", "？"
        };
        return containsAnyPattern(query, questionPatterns);
    }
    
    /**
     * 检测请求模式
     */
    private boolean containsRequestPatterns(String query) {
        String[] requestPatterns = {
            "帮我", "请", "能帮", "协助", "支持", "处理",
            "help", "please", "assist", "support", "handle", "process",
            "我需要", "我想要", "希望", "需要你",
            "i need", "i want", "i would like", "could you", "can you"
        };
        return containsAnyPattern(query, requestPatterns);
    }
    
    /**
     * 检测分析模式
     */
    private boolean containsAnalysisPatterns(String query) {
        String[] analysisPatterns = {
            "分析", "总结", "归纳", "梳理", "整理", "评估", "评价",
            "analyze", "analysis", "summarize", "summary", "evaluate", "assessment",
            "统计", "计算", "对比", "比较", "研究",
            "statistics", "calculate", "compare", "comparison", "research"
        };
        return containsAnyPattern(query, analysisPatterns);
    }
    
    /**
     * 检测搜索模式
     */
    private boolean containsSearchPatterns(String query) {
        String[] searchPatterns = {
            "查找", "搜索", "寻找", "找到", "检索", "查询",
            "search", "find", "look for", "retrieve", "query", "locate",
            "有没有", "存在", "包含", "关于",
            "about", "regarding", "concerning", "related to"
        };
        return containsAnyPattern(query, searchPatterns);
    }
    
    /**
     * 检测比较模式
     */
    private boolean containsComparisonPatterns(String query) {
        String[] comparisonPatterns = {
            "比较", "对比", "区别", "差异", "不同", "相同", "类似",
            "compare", "comparison", "difference", "similar", "versus", "vs",
            "哪个更好", "优缺点", "优势", "劣势",
            "which is better", "pros and cons", "advantages", "disadvantages"
        };
        return containsAnyPattern(query, comparisonPatterns);
    }
    
    /**
     * 检测解释模式
     */
    private boolean containsExplanationPatterns(String query) {
        String[] explanationPatterns = {
            "解释", "说明", "阐述", "详细", "具体", "原理", "机制",
            "explain", "explanation", "describe", "detail", "elaborate",
            "为什么会", "原因", "因为", "由于",
            "why does", "reason", "because", "due to", "cause"
        };
        return containsAnyPattern(query, explanationPatterns);
    }
    
    /**
     * 检测创建模式
     */
    private boolean containsCreationPatterns(String query) {
        String[] creationPatterns = {
            "创建", "生成", "制作", "编写", "写", "设计", "构建",
            "create", "generate", "make", "write", "design", "build", "construct",
            "新建", "建立", "开发", "实现",
            "develop", "implement", "establish", "set up"
        };
        return containsAnyPattern(query, creationPatterns);
    }
    
    /**
     * 检查查询是否包含任何指定模式
     */
    private boolean containsAnyPattern(String query, String[] patterns) {
        for (String pattern : patterns) {
            if (query.contains(pattern)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 分析用户偏好语言
     */
    private String analyzePreferredLanguage(String query) {
        if (query == null) return "unknown";
        
        // 简单的语言检测
        boolean hasChinese = query.matches(".*[\u4e00-\u9fa5].*");
        boolean hasEnglish = query.matches(".*[a-zA-Z].*");
        
        if (hasChinese && !hasEnglish) {
            return "chinese";
        } else if (hasEnglish && !hasChinese) {
            return "english";
        } else if (hasChinese && hasEnglish) {
            return "mixed";
        } else {
            return "unknown";
        }
    }

    /**
     * 分析专业领域
     */
    private String analyzeDomain(String query) {
        if (query == null) return "general";
        
        String lowerQuery = query.toLowerCase();
        
        if (lowerQuery.contains("技术") || lowerQuery.contains("programming") || lowerQuery.contains("代码")) {
            return "technology";
        } else if (lowerQuery.contains("商业") || lowerQuery.contains("business") || lowerQuery.contains("市场")) {
            return "business";
        } else if (lowerQuery.contains("教育") || lowerQuery.contains("education") || lowerQuery.contains("学习")) {
            return "education";
        } else if (lowerQuery.contains("医疗") || lowerQuery.contains("health") || lowerQuery.contains("医学")) {
            return "healthcare";
        } else {
            return "general";
        }
    }
    
    /**
     * 分析用户行业
     */
    private String analyzeIndustry(String query) {
        if (query == null) return "unknown";
        
        String lowerQuery = query.toLowerCase();
        
        if (lowerQuery.contains("学生") || lowerQuery.contains("student") || lowerQuery.contains("学校") || lowerQuery.contains("作业") || lowerQuery.contains("论文")) {
            return "student";
        } else if (lowerQuery.contains("企业") || lowerQuery.contains("公司") || lowerQuery.contains("工作") || lowerQuery.contains("employee") || lowerQuery.contains("职场")) {
            return "enterprise";
        } else if (lowerQuery.contains("研究") || lowerQuery.contains("科研") || lowerQuery.contains("researcher") || lowerQuery.contains("学术")) {
            return "researcher";
        } else if (lowerQuery.contains("开发") || lowerQuery.contains("程序员") || lowerQuery.contains("developer") || lowerQuery.contains("工程师")) {
            return "developer";
        } else if (lowerQuery.contains("老师") || lowerQuery.contains("教师") || lowerQuery.contains("teacher") || lowerQuery.contains("教授")) {
            return "educator";
        } else {
            return "general";
        }
    }
    
    /**
     * 分析使用场景
     */
    private String analyzeUseCase(String query) {
        if (query == null) return "unknown";
        
        String lowerQuery = query.toLowerCase();
        
        if (lowerQuery.contains("查询") || lowerQuery.contains("搜索") || lowerQuery.contains("找") || lowerQuery.contains("search") || lowerQuery.contains("find")) {
            return "knowledge_search";
        } else if (lowerQuery.contains("总结") || lowerQuery.contains("摘要") || lowerQuery.contains("summary") || lowerQuery.contains("概括")) {
            return "document_summary";
        } else if (lowerQuery.contains("问题") || lowerQuery.contains("疑问") || lowerQuery.contains("question") || lowerQuery.contains("怎么") || lowerQuery.contains("如何")) {
            return "question_answer";
        } else if (lowerQuery.contains("分析") || lowerQuery.contains("analyze") || lowerQuery.contains("解释") || lowerQuery.contains("explain")) {
            return "content_analysis";
        } else if (lowerQuery.contains("翻译") || lowerQuery.contains("translate") || lowerQuery.contains("转换")) {
            return "translation";
        } else if (lowerQuery.contains("写") || lowerQuery.contains("生成") || lowerQuery.contains("create") || lowerQuery.contains("generate")) {
            return "content_generation";
        } else {
            return "general_chat";
        }
    }
    
    /**
     * 提取高频实体
     */
    private List<String> extractFrequentEntities(String query) {
        List<String> entities = new ArrayList<>();
        if (query == null) return entities;
        
        String lowerQuery = query.toLowerCase();
        
        // 技术相关实体
        if (lowerQuery.contains("java")) entities.add("Java");
        if (lowerQuery.contains("python")) entities.add("Python");
        if (lowerQuery.contains("spring")) entities.add("Spring");
        if (lowerQuery.contains("ai") || lowerQuery.contains("人工智能")) entities.add("AI");
        if (lowerQuery.contains("机器学习") || lowerQuery.contains("machine learning")) entities.add("机器学习");
        if (lowerQuery.contains("数据库") || lowerQuery.contains("database")) entities.add("数据库");
        if (lowerQuery.contains("前端") || lowerQuery.contains("frontend")) entities.add("前端开发");
        if (lowerQuery.contains("后端") || lowerQuery.contains("backend")) entities.add("后端开发");
        
        // 业务相关实体
        if (lowerQuery.contains("产品") || lowerQuery.contains("product")) entities.add("产品管理");
        if (lowerQuery.contains("项目") || lowerQuery.contains("project")) entities.add("项目管理");
        if (lowerQuery.contains("营销") || lowerQuery.contains("marketing")) entities.add("市场营销");
        if (lowerQuery.contains("销售") || lowerQuery.contains("sales")) entities.add("销售");
        
        // 学术相关实体
        if (lowerQuery.contains("论文") || lowerQuery.contains("paper")) entities.add("学术论文");
        if (lowerQuery.contains("研究") || lowerQuery.contains("research")) entities.add("科学研究");
        if (lowerQuery.contains("实验") || lowerQuery.contains("experiment")) entities.add("实验");
        
        return entities;
    }
    
    /**
     * 根据用户领域调整语言风格
     */
    private String getStyleAdjustmentByDomain(String domain, String experienceLevel) {
        if (domain == null) return "";
        
        StringBuilder adjustment = new StringBuilder();
        
        switch (domain.toLowerCase()) {
            case "technology":
                if ("beginner".equals(experienceLevel)) {
                    adjustment.append("请使用通俗易懂的语言解释技术概念，避免过于复杂的专业术语。");
                } else {
                    adjustment.append("可以使用专业的技术术语和深入的技术细节。");
                }
                break;
            case "business":
                adjustment.append("请使用商业化的语言，关注实际应用和商业价值。");
                break;
            case "education":
                adjustment.append("请使用教学式的语言，提供清晰的解释和实例。");
                break;
            case "healthcare":
                adjustment.append("请使用准确、专业的医疗术语，确保信息的准确性。");
                break;
            default:
                adjustment.append("请使用友好、易懂的语言进行交流。");
        }
        
        return adjustment.toString();
    }
    
    /**
     * 根据用户行业和使用场景定制能力展示
     */
    private String getCustomizedCapabilities(String industry, String useCase) {
        StringBuilder capabilities = new StringBuilder("我的主要能力包括：");
        
        if ("student".equals(industry)) {
            capabilities.append("\n- 学术论文查询和总结");
            capabilities.append("\n- 作业辅导和知识解答");
            capabilities.append("\n- 学习资料整理和分析");
            capabilities.append("\n- 研究方法指导");
        } else if ("enterprise".equals(industry)) {
            capabilities.append("\n- 企业文档检索和分析");
            capabilities.append("\n- 业务流程咨询");
            capabilities.append("\n- 项目管理支持");
            capabilities.append("\n- 行业趋势分析");
        } else if ("developer".equals(industry)) {
            capabilities.append("\n- 技术文档查询和解释");
            capabilities.append("\n- 代码问题诊断和建议");
            capabilities.append("\n- 架构设计咨询");
            capabilities.append("\n- 最佳实践推荐");
        } else {
            capabilities.append("\n- 智能问答和知识检索");
            capabilities.append("\n- 文档分析和内容总结");
            capabilities.append("\n- 多轮对话和上下文理解");
            capabilities.append("\n- 专业领域咨询和建议");
        }
        
        // 根据使用场景添加特定能力
        if ("document_summary".equals(useCase)) {
            capabilities.append("\n- 专业的文档摘要和要点提取");
        } else if ("knowledge_search".equals(useCase)) {
            capabilities.append("\n- 精准的知识库搜索和信息定位");
        }
        
        return capabilities.toString();
    }
    
    /**
     * 根据用户画像定制欢迎信息（增强版）
     */
    private String getPersonalizedWelcome(UserProfile userProfile) {
        if (userProfile == null) {
            return welcomeMessage;
        }
        
        StringBuilder welcome = new StringBuilder();
        
        // 添加时间感知的问候语
        String timeGreeting = getTimeBasedGreeting();
        welcome.append(timeGreeting);
        
        // 根据行业和领域定制欢迎语
        String industry = userProfile.getIndustry();
        String domain = userProfile.getDomain();
        
        if ("student".equals(industry)) {
            welcome.append("欢迎使用智能学习助手！");
            if ("technology".equals(domain)) {
                welcome.append("我可以帮助您学习编程技术、理解算法原理，并协助完成技术项目。");
            } else if ("business".equals(domain)) {
                welcome.append("我可以协助您进行商业案例分析、市场研究和商业计划制定。");
            } else {
                welcome.append("我可以帮助您进行学术研究、论文写作和知识学习。");
            }
        } else if ("enterprise".equals(industry)) {
            welcome.append("欢迎使用企业智能助手！");
            if ("technology".equals(domain)) {
                welcome.append("我可以协助您进行技术架构设计、系统优化和技术决策支持。");
            } else if ("finance".equals(domain)) {
                welcome.append("我可以帮助您分析财务数据、制定投资策略和风险评估。");
            } else {
                welcome.append("我可以协助您处理业务文档、项目管理和决策支持。");
            }
        } else if ("developer".equals(industry)) {
            welcome.append("欢迎使用开发者智能助手！");
            if ("frontend".equals(domain)) {
                welcome.append("我可以帮助您解决前端开发问题、UI/UX设计和性能优化。");
            } else if ("backend".equals(domain)) {
                welcome.append("我可以协助您进行后端架构设计、数据库优化和API开发。");
            } else {
                welcome.append("我可以帮助您解决技术问题、代码优化和架构设计。");
            }
        } else if ("researcher".equals(industry)) {
            welcome.append("欢迎使用科研智能助手！");
            if ("ai".equals(domain)) {
                welcome.append("我可以协助您进行AI算法研究、模型优化和论文写作。");
            } else {
                welcome.append("我可以协助您进行文献调研、数据分析和研究方法指导。");
            }
        } else {
            welcome.append(welcomeMessage);
        }
        
        // 根据经验水平调整语言风格
        String experienceLevel = userProfile.getExperienceLevel();
        if ("beginner".equals(experienceLevel)) {
            welcome.append(" 我会用通俗易懂的方式为您解释复杂概念。");
        } else if ("expert".equals(experienceLevel)) {
            welcome.append(" 我可以与您深入探讨专业技术细节。");
        }
        
        // 根据使用场景添加具体引导
        String useCase = userProfile.getUseCase();
        if ("document_summary".equals(useCase)) {
            welcome.append(" 我特别擅长文档总结和要点提取，支持多种格式文档分析。");
        } else if ("knowledge_search".equals(useCase)) {
            welcome.append(" 我可以帮您快速检索相关知识，并提供准确的信息来源。");
        } else if ("question_answer".equals(useCase)) {
            welcome.append(" 我很乐意回答您的问题，并提供详细的解释和示例。");
        } else if ("code_review".equals(useCase)) {
            welcome.append(" 我可以帮您审查代码质量、发现潜在问题并提供优化建议。");
        }
        
        // 根据兴趣领域添加个性化提示
        List<String> interests = userProfile.getInterests();
        if (interests != null && !interests.isEmpty()) {
            welcome.append(" 我注意到您对");
            for (int i = 0; i < Math.min(interests.size(), 2); i++) {
                if (i > 0) welcome.append("、");
                welcome.append(interests.get(i));
            }
            welcome.append("等领域感兴趣，我可以为您提供相关的深度内容。");
        }
        
        // 添加互动提示
        welcome.append("\n\n💡 您可以直接提问、上传文档或描述您的需求，我会为您提供最合适的帮助！");
        
        return welcome.toString();
    }
    
    /**
     * 获取基于时间的问候语
     */
    private String getTimeBasedGreeting() {
        LocalDateTime now = LocalDateTime.now();
        int hour = now.getHour();
        
        if (hour >= 5 && hour < 12) {
            return "早上好！";
        } else if (hour >= 12 && hour < 18) {
            return "下午好！";
        } else if (hour >= 18 && hour < 22) {
            return "晚上好！";
        } else {
            return "您好！";
        }
    }
    
    /**
     * 分析经验水平
     */
    private String analyzeExperienceLevel(String query) {
        if (query == null) return "unknown";
        
        String lowerQuery = query.toLowerCase();
        
        if (lowerQuery.contains("初学") || lowerQuery.contains("新手") || lowerQuery.contains("beginner") || 
            lowerQuery.contains("刚开始") || lowerQuery.contains("不懂") || lowerQuery.contains("基础")) {
            return "beginner";
        } else if (lowerQuery.contains("高级") || lowerQuery.contains("专家") || lowerQuery.contains("expert") || 
                   lowerQuery.contains("资深") || lowerQuery.contains("深入") || lowerQuery.contains("advanced")) {
            return "advanced";
        } else if (lowerQuery.contains("中级") || lowerQuery.contains("intermediate") || 
                   lowerQuery.contains("有经验") || lowerQuery.contains("熟悉")) {
            return "intermediate";
        } else {
            return "intermediate"; // 默认中级
        }
    }
    
    /**
     * 分析兴趣领域
     */
    private List<String> analyzeInterests(String query) {
        List<String> interests = new ArrayList<>();
        if (query == null) return interests;
        
        String lowerQuery = query.toLowerCase();
        
        // 技术兴趣
        if (lowerQuery.contains("编程") || lowerQuery.contains("programming") || lowerQuery.contains("代码")) {
            interests.add("编程开发");
        }
        if (lowerQuery.contains("ai") || lowerQuery.contains("人工智能") || lowerQuery.contains("机器学习")) {
            interests.add("人工智能");
        }
        if (lowerQuery.contains("数据") || lowerQuery.contains("data") || lowerQuery.contains("分析")) {
            interests.add("数据分析");
        }
        
        // 业务兴趣
        if (lowerQuery.contains("管理") || lowerQuery.contains("management") || lowerQuery.contains("领导")) {
            interests.add("管理");
        }
        if (lowerQuery.contains("创业") || lowerQuery.contains("startup") || lowerQuery.contains("商业")) {
            interests.add("创业商业");
        }
        
        // 学习兴趣
        if (lowerQuery.contains("学习") || lowerQuery.contains("learning") || lowerQuery.contains("知识")) {
            interests.add("持续学习");
        }
        if (lowerQuery.contains("研究") || lowerQuery.contains("research") || lowerQuery.contains("探索")) {
            interests.add("研究探索");
        }
        
        return interests;
    }

    /**
     * 为首次对话增强响应
     */
    private ChatClientResponse enhanceResponseForFirstConversation(ChatClientResponse originalResponse, String conversationId) {
        // 记录首次对话处理日志
        log.info("首次对话处理完成: conversationId={}", conversationId);
        
        // 在Spring AI 1.0.1中，直接返回原始响应
        // 元数据增强功能可以通过其他方式实现
        return originalResponse;
    }

    /**
     * 获取首次对话统计信息
     */
    public FirstConversationStats getFirstConversationStats() {
        // 这里可以实现统计逻辑，比如记录首次对话的数量、类型等
        return FirstConversationStats.builder()
                .totalFirstConversations(0) // 简化实现
                .todayFirstConversations(0)
                .averageFirstResponseTime(0.0)
                .build();
    }

    /**
     * 用户画像类
     */
    public static class UserProfile {
        private String userId;
        private LocalDateTime firstInteractionTime;
        private String initialQuery;
        private String queryType;
        private String preferredLanguage;
        private String domain;
        // 新增用户画像维度
        private String industry;  // 用户行业：企业员工/学生/研究人员等
        private String useCase;   // 使用场景：知识库查询/文档总结/问题解答等
        private List<String> frequentEntities; // 高频提及实体：产品名/技术术语等
        private String experienceLevel; // 经验水平：初级/中级/高级
        private List<String> interests; // 兴趣领域

        public static UserProfileBuilder builder() {
            return new UserProfileBuilder();
        }

        // Getters and setters
        public String getUserId() { return userId; }
        public void setUserId(String userId) { this.userId = userId; }
        
        public LocalDateTime getFirstInteractionTime() { return firstInteractionTime; }
        public void setFirstInteractionTime(LocalDateTime firstInteractionTime) { this.firstInteractionTime = firstInteractionTime; }
        
        public String getInitialQuery() { return initialQuery; }
        public void setInitialQuery(String initialQuery) { this.initialQuery = initialQuery; }
        
        public String getQueryType() { return queryType; }
        public void setQueryType(String queryType) { this.queryType = queryType; }
        
        public String getPreferredLanguage() { return preferredLanguage; }
        public void setPreferredLanguage(String preferredLanguage) { this.preferredLanguage = preferredLanguage; }
        
        public String getDomain() { return domain; }
        public void setDomain(String domain) { this.domain = domain; }
        
        public String getIndustry() { return industry; }
        public void setIndustry(String industry) { this.industry = industry; }
        
        public String getUseCase() { return useCase; }
        public void setUseCase(String useCase) { this.useCase = useCase; }
        
        public List<String> getFrequentEntities() { return frequentEntities; }
        public void setFrequentEntities(List<String> frequentEntities) { this.frequentEntities = frequentEntities; }
        
        public String getExperienceLevel() { return experienceLevel; }
        public void setExperienceLevel(String experienceLevel) { this.experienceLevel = experienceLevel; }
        
        public List<String> getInterests() { return interests; }
        public void setInterests(List<String> interests) { this.interests = interests; }

        public static class UserProfileBuilder {
            private String userId;
            private LocalDateTime firstInteractionTime;
            private String initialQuery;
            private String queryType;
            private String preferredLanguage;
            private String domain;
            // 新增用户画像维度
            private String industry;
            private String useCase;
            private List<String> frequentEntities;
            private String experienceLevel;
            private List<String> interests;

            public UserProfileBuilder userId(String userId) {
                this.userId = userId;
                return this;
            }

            public UserProfileBuilder firstInteractionTime(LocalDateTime firstInteractionTime) {
                this.firstInteractionTime = firstInteractionTime;
                return this;
            }

            public UserProfileBuilder initialQuery(String initialQuery) {
                this.initialQuery = initialQuery;
                return this;
            }

            public UserProfileBuilder queryType(String queryType) {
                this.queryType = queryType;
                return this;
            }

            public UserProfileBuilder preferredLanguage(String preferredLanguage) {
                this.preferredLanguage = preferredLanguage;
                return this;
            }

            public UserProfileBuilder domain(String domain) {
                this.domain = domain;
                return this;
            }

            public UserProfileBuilder industry(String industry) {
                this.industry = industry;
                return this;
            }

            public UserProfileBuilder useCase(String useCase) {
                this.useCase = useCase;
                return this;
            }

            public UserProfileBuilder frequentEntities(List<String> frequentEntities) {
                this.frequentEntities = frequentEntities;
                return this;
            }

            public UserProfileBuilder experienceLevel(String experienceLevel) {
                this.experienceLevel = experienceLevel;
                return this;
            }

            public UserProfileBuilder interests(List<String> interests) {
                this.interests = interests;
                return this;
            }

            public UserProfile build() {
                UserProfile profile = new UserProfile();
                profile.setUserId(this.userId);
                profile.setFirstInteractionTime(this.firstInteractionTime);
                profile.setInitialQuery(this.initialQuery);
                profile.setQueryType(this.queryType);
                profile.setPreferredLanguage(this.preferredLanguage);
                profile.setDomain(this.domain);
                profile.setIndustry(this.industry);
                profile.setUseCase(this.useCase);
                profile.setFrequentEntities(this.frequentEntities);
                profile.setExperienceLevel(this.experienceLevel);
                profile.setInterests(this.interests);
                return profile;
            }
        }
    }

    /**
     * 首次对话统计信息类
     */
    public static class FirstConversationStats {
        private int totalFirstConversations;
        private int todayFirstConversations;
        private double averageFirstResponseTime;

        public static FirstConversationStatsBuilder builder() {
            return new FirstConversationStatsBuilder();
        }

        // Getters and setters
        public int getTotalFirstConversations() { return totalFirstConversations; }
        public void setTotalFirstConversations(int totalFirstConversations) { this.totalFirstConversations = totalFirstConversations; }
        
        public int getTodayFirstConversations() { return todayFirstConversations; }
        public void setTodayFirstConversations(int todayFirstConversations) { this.todayFirstConversations = todayFirstConversations; }
        
        public double getAverageFirstResponseTime() { return averageFirstResponseTime; }
        public void setAverageFirstResponseTime(double averageFirstResponseTime) { this.averageFirstResponseTime = averageFirstResponseTime; }

        public static class FirstConversationStatsBuilder {
            private int totalFirstConversations;
            private int todayFirstConversations;
            private double averageFirstResponseTime;

            public FirstConversationStatsBuilder totalFirstConversations(int totalFirstConversations) {
                this.totalFirstConversations = totalFirstConversations;
                return this;
            }

            public FirstConversationStatsBuilder todayFirstConversations(int todayFirstConversations) {
                this.todayFirstConversations = todayFirstConversations;
                return this;
            }

            public FirstConversationStatsBuilder averageFirstResponseTime(double averageFirstResponseTime) {
                this.averageFirstResponseTime = averageFirstResponseTime;
                return this;
            }

            public FirstConversationStats build() {
                FirstConversationStats stats = new FirstConversationStats();
                stats.setTotalFirstConversations(this.totalFirstConversations);
                stats.setTodayFirstConversations(this.todayFirstConversations);
                stats.setAverageFirstResponseTime(this.averageFirstResponseTime);
                return stats;
            }
        }
    }
}