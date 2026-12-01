package com.atguigu.kmp.config;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.ThreadPoolExecutor;

/**
 * 手动任务执行器配置。
 */
@Configuration
public class KnowledgeQuestionClusterCheckConfig {

    /**
     * 千问二次语义判断的系统提示。
     *
     * <p>只做"是否同一意图"的二分类，不做归并、不改写问题；输出长度压到最小，
     * 既降低 token 消耗，也让结构化解析更稳定。</p>
     */
    private static final String SEMANTIC_CHECK_SYSTEM_PROMPT = """
            你是知识库问题归并助手。判断用户问题与标准问题是否表达同一个咨询意图。
            判定规则：
            1. 核心对象、动作、约束条件一致，只是措辞、语序、口语化程度不同，视为同一意图；
            2. 对象不同、约束条件不同，或一个问"怎么做"一个问"为什么"，视为不同意图；
            3. 信息不足时按不同意图处理，避免错误合并。
            只输出 JSON：{"match": true} 或 {"match": false}，不要输出解释。
            """;

    /**
     * 手动检测任务单线程有界执行器。
     * core = max = 1：同时只有一个批次在跑，避免并发建簇和计数错乱。
     *
     * @return 检测任务执行器
     */
    @Bean("questionClusterCheckExecutor")
    public ThreadPoolTaskExecutor questionClusterCheckExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(1);
        executor.setMaxPoolSize(1);
        executor.setQueueCapacity(100);
        executor.setThreadNamePrefix("question-cluster-check-");
        // 队列满直接拒绝，由 submitTask 捕获后把任务标记为失败
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        executor.initialize();
        return executor;
    }

    /**
     * 问题簇语义判断专用 ChatClient。
     *
     * <p>Builder 由 spring-ai-starter-model-openai 依据 spring.ai.openai.* 自动装配，
     * base-url 指向 DashScope 兼容端点，模型与温度同样来自配置文件。</p>
     *
     * @param builder 自动装配的 ChatClient 构建器
     * @return 带固定系统提示的客户端
     */
    @Bean("questionClusterSemanticChatClient")
    public ChatClient questionClusterSemanticChatClient(ChatClient.Builder builder) {
        return builder.defaultSystem(SEMANTIC_CHECK_SYSTEM_PROMPT).build();
    }
}
