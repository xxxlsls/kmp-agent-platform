package com.atguigu.kmp.client;

import com.atguigu.kmp.dto.KnowledgeQuestionClusterSemanticResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

/**
 * 千问二次语义判断客户端。
 *
 * <p>向量相似度只能说明"看起来像"，中等分数区间必须再让大模型确认一次，
 * 避免把同一知识单元下不同意图的问题合并成一个簇。</p>
 */
@Slf4j
@Component
public class KnowledgeQuestionSemanticClient {

    private final ChatClient chatClient;

    public KnowledgeQuestionSemanticClient(
            @Qualifier("questionClusterSemanticChatClient") ChatClient chatClient) {
        this.chatClient = chatClient;
    }

    /**
     * 判断用户问题与标准问题是否属于同一咨询意图。
     *
     * <p>调用失败或模型输出无法解析时返回 false：宁可多建一个簇，
     * 也不把两个不相关问题合并，后续可在问题管理里人工合并。</p>
     *
     * @param question        待检测的用户问题
     * @param standardQuestion 候选问题簇的标准问题
     * @return true 表示同一意图
     */
    public boolean isSameQuestion(String question, String standardQuestion) {
        if (question == null || question.isBlank()
                || standardQuestion == null || standardQuestion.isBlank()) {
            return false;
        }

        String userContent = "用户问题：" + question + "\n标准问题：" + standardQuestion;
        try {
            KnowledgeQuestionClusterSemanticResult result = chatClient.prompt()
                    .user(userContent)
                    .call()
                    .entity(KnowledgeQuestionClusterSemanticResult.class);
            return result != null && Boolean.TRUE.equals(result.getMatch());
        } catch (RuntimeException exception) {
            log.warn("[问题簇检测][语义判断失败] 用户问题={}，异常类型={}，原因={}",
                    question, exception.getClass().getSimpleName(), exception.getMessage());
            return false;
        }
    }
}
