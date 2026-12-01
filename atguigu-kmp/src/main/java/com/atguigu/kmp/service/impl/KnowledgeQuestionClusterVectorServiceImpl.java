package com.atguigu.kmp.service.impl;

import com.atguigu.kmp.client.KnowledgeQwenEmbeddingClient;
import com.atguigu.kmp.dto.QuestionClusterVectorHit;
import com.atguigu.kmp.entity.KnowledgeQuestionCluster;
import com.atguigu.kmp.entity.KnowledgeUnit;
import com.atguigu.kmp.service.KnowledgeQuestionClusterVectorService;
import com.atguigu.kmp.service.KnowledgeUnitService;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.ruoyi.common.exception.ServiceException;
import io.milvus.client.MilvusServiceClient;
import io.milvus.grpc.SearchResults;
import io.milvus.param.MetricType;
import io.milvus.param.R;
import io.milvus.param.collection.FlushParam;
import io.milvus.param.dml.DeleteParam;
import io.milvus.param.dml.SearchParam;
import io.milvus.param.dml.UpsertParam;
import io.milvus.response.SearchResultsWrapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 基于 kmp_question_cluster 自定义 Collection 的向量实现。
 *
 * <p>Collection 只有四个字段：question_cluster_id、knowledge_unit_id、item_name、embedding，
 * 字段名必须与 KnowledgeMilvusClient 建表时完全一致，否则写入会被 Milvus 拒绝。</p>
 */
@Slf4j
@Service
public class KnowledgeQuestionClusterVectorServiceImpl implements KnowledgeQuestionClusterVectorService {

    @Autowired
    private MilvusServiceClient milvusServiceClient;

    @Autowired
    private KnowledgeQwenEmbeddingClient knowledgeQwenEmbeddingClient;

    @Autowired
    private KnowledgeUnitService knowledgeUnitService;

    @Value("${kmp.milvus.collection-name:kmp_question_cluster}")
    private String collectionName;

    @Override
    public void saveQuestionClusterVector(KnowledgeQuestionCluster cluster) {
        // 单元被逻辑删除时查不到，这里直接抛异常让上层把 vectorSynced 记为 false，
        // 避免写入一条 item_name 为空的脏向量。
        KnowledgeUnit unit = knowledgeUnitService.getById(cluster.getKnowledgeUnitId());
        if (unit == null) {
            throw new ServiceException("知识单元不存在，无法同步问题簇向量");
        }

        float[] vector = knowledgeQwenEmbeddingClient.embed(cluster.getStandardQuestion());

        // milvus-sdk-java 2.4.x 的 withRows 接收 List<com.google.gson.JsonObject>，
        // 不是 fastjson 的 JSONObject，包名别导错。
        JsonObject row = new JsonObject();
        row.addProperty("question_cluster_id", cluster.getId());
        row.addProperty("knowledge_unit_id", cluster.getKnowledgeUnitId());
        row.addProperty("item_name", unit.getKnowledgeUnitName());

        JsonArray embedding = new JsonArray();
        for (float value : vector) {
            embedding.add(value);
        }
        row.add("embedding", embedding);

        R<?> upsertResult = milvusServiceClient.upsert(UpsertParam.newBuilder()
                .withCollectionName(collectionName)
                .withRows(Collections.singletonList(row))
                .build());
        assertSuccess(upsertResult, "写入问题簇向量失败");

        // 主动 flush，让数据立刻落到磁盘，Attu 之类的工具才能马上看到行数变化。
        // 数据量大时可以去掉，交给 Milvus 自动落盘。
        milvusServiceClient.flush(FlushParam.newBuilder()
                .withCollectionNames(Collections.singletonList(collectionName))
                .build());

        log.info("问题簇向量写入成功，clusterId={}，knowledgeUnitId={}",
                cluster.getId(), cluster.getKnowledgeUnitId());
    }

    @Override
    public void deleteQuestionClusterVector(Long questionClusterId) {
        if (questionClusterId == null) {
            throw new ServiceException("问题簇ID不能为空");
        }
        // questionClusterId 是 Long，拼进表达式不存在注入风险；若换成字符串条件必须改为参数化方式。
        R<?> deleteResult = milvusServiceClient.delete(DeleteParam.newBuilder()
                .withCollectionName(collectionName)
                .withExpr("question_cluster_id == " + questionClusterId)
                .build());
        assertSuccess(deleteResult, "删除问题簇向量失败");

        log.info("问题簇向量删除成功，clusterId={}", questionClusterId);
    }

    @Override
    public QuestionClusterVectorHit findMostSimilar(float[] vector, List<String> itemNames, int topK) {
        if (vector == null || vector.length == 0) {
            throw new ServiceException("检索向量不能为空");
        }

        List<Float> queryVector = new ArrayList<>(vector.length);
        for (float value : vector) {
            queryVector.add(value);
        }

        SearchParam.Builder builder = SearchParam.newBuilder()
                .withCollectionName(collectionName)
                // 与建索引时保持同一度量方式，否则分数含义会变
                .withMetricType(MetricType.COSINE)
                .withVectorFieldName("embedding")
                .withFloatVectors(Collections.singletonList(queryVector))
                .withTopK(topK)
                .withOutFields(Collections.singletonList("question_cluster_id"));

        // 按知识单元名称过滤，缩小召回范围；名称为空时退化为全库检索
        String itemNameExpr = buildItemNameExpr(itemNames);
        if (itemNameExpr != null) {
            builder.withExpr(itemNameExpr);
        }

        R<SearchResults> searchResult = milvusServiceClient.search(builder.build());
        assertSuccess(searchResult, "检索问题簇向量失败");

        SearchResultsWrapper wrapper = new SearchResultsWrapper(searchResult.getData().getResults());
        List<SearchResultsWrapper.IDScore> scores = wrapper.getIDScore(0);
        if (scores == null || scores.isEmpty()) {
            return null;
        }

        SearchResultsWrapper.IDScore top = scores.get(0);
        QuestionClusterVectorHit hit = new QuestionClusterVectorHit();
        hit.setQuestionClusterId(top.getLongID());
        hit.setScore(top.getScore());
        return hit;
    }

    /**
     * 拼接 item_name 过滤表达式；没有有效名称时返回 null。
     * 名称来自业务数据，必须转义引号和反斜杠，避免表达式被截断。
     */
    private String buildItemNameExpr(List<String> itemNames) {
        if (itemNames == null || itemNames.isEmpty()) {
            return null;
        }
        String joined = itemNames.stream()
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(name -> !name.isEmpty())
                .distinct()
                .map(name -> "\"" + name.replace("\\", "\\\\").replace("\"", "\\\"") + "\"")
                .collect(Collectors.joining(","));
        return joined.isEmpty() ? null : "item_name in [" + joined + "]";
    }

    /** SDK 不会因为业务错误抛异常，而是把错误放在 R.status 里，必须显式判断。 */
    private void assertSuccess(R<?> result, String message) {
        if (result.getStatus() != R.Status.Success.getCode()) {
            throw new ServiceException(message + "：" + result.getMessage());
        }
    }
}
