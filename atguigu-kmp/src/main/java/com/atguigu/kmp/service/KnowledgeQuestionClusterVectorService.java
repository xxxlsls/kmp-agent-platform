package com.atguigu.kmp.service;

import com.atguigu.kmp.dto.QuestionClusterVectorHit;
import com.atguigu.kmp.entity.KnowledgeQuestionCluster;

import java.util.List;

/**
 * 问题簇向量维护服务：负责把 MySQL 中的问题簇同步到 Milvus。
 */
public interface KnowledgeQuestionClusterVectorService {

    /**
     * 按问题簇主键幂等写入向量。
     * 新增和编辑都走这个方法，内部使用 upsert，同一 id 重复调用不会产生重复行。
     *
     * @param cluster 已落库、id 有值的问题簇
     */
    void saveQuestionClusterVector(KnowledgeQuestionCluster cluster);

    /**
     * 按问题簇主键删除向量。
     *
     * @param questionClusterId 问题簇主键
     */
    void deleteQuestionClusterVector(Long questionClusterId);

    /**
     * 在指定知识单元范围内召回最相似的问题簇。
     *
     * <p>用 item_name 做标量过滤，把候选限制在当次查询命中的知识单元内，
     * 避免跨单元把语义相近的问题错误合并。</p>
     *
     * @param vector    待检索的稠密向量
     * @param itemNames 当次查询命中的知识单元名称，为空时不过滤
     * @param topK      最多返回多少条候选，仅取最相似的一条
     * @return 最相似的候选；没有结果时返回 null
     */
    QuestionClusterVectorHit findMostSimilar(float[] vector, List<String> itemNames, int topK);
}
