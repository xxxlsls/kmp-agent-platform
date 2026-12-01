package com.atguigu.kmp.client;

import com.atguigu.kmp.config.KmpConfig;
import com.atguigu.kmp.entity.KnowledgeQuestionCluster;
import com.ruoyi.common.exception.ServiceException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * FAQ Elasticsearch 文档客户端。
 *
 * <p>ES 只保存问题簇 ID 和标准问题两个字段，答案与各类计数都在 MySQL。
 * 本类只负责"把 ES 的 HTTP 接口翻译成 Java 方法"，不做发布状态等业务判断。</p>
 */
@Slf4j
@Component
public class FaqSearchClient {

    /** ES 文档中的问题簇 ID 字段，与索引 mapping 保持一致。 */
    private static final String FIELD_CLUSTER_ID = "question_cluster_id";

    /** ES 文档中的标准问题字段。 */
    private static final String FIELD_STANDARD_QUESTION = "standard_question";

    @Autowired
    @Qualifier("faqSearchRestClient")
    private RestClient restClient;

    @Autowired
    private KmpConfig kmpConfig;

    /**
     * 创建或覆盖 FAQ 联想文档。
     * ES 的 PUT _doc/{id} 是"存文件"语义：不存在返回 201，已存在返回 200 并覆盖。
     *
     * @param cluster 已校验的问题簇
     */
    public void saveFaq(KnowledgeQuestionCluster cluster) {
        Map<String, Object> document = new HashMap<>();
        document.put(FIELD_CLUSTER_ID, cluster.getId());
        document.put(FIELD_STANDARD_QUESTION, cluster.getStandardQuestion());

        ResponseEntity<Void> response = restClient.put()
                .uri("/{indexName}/_doc/{questionClusterId}",
                        kmpConfig.getFaqSearchIndexName(), cluster.getId())
                .contentType(MediaType.APPLICATION_JSON)
                .body(document)
                .retrieve()
                .toBodilessEntity();

        int statusCode = response.getStatusCode().value();
        if (statusCode == 201) {
            log.debug("FAQ 文档新建成功，questionClusterId={}", cluster.getId());
        } else if (statusCode == 200) {
            log.debug("FAQ 文档覆盖更新成功，questionClusterId={}", cluster.getId());
        } else {
            log.warn("FAQ 文档写入返回非预期状态码，questionClusterId={}，status={}",
                    cluster.getId(), statusCode);
            throw new ServiceException("FAQ 搜索服务暂时不可用");
        }
    }

    /**
     * 幂等删除 FAQ 联想文档。
     * 不挂 onStatus 的话，404 会在 retrieve() 阶段抛异常，走不到下面的分支。
     *
     * @param questionClusterId 问题簇 ID
     */
    public void deleteFaq(Long questionClusterId) {
        ResponseEntity<Void> response = restClient.delete()
                .uri("/{indexName}/_doc/{questionClusterId}",
                        kmpConfig.getFaqSearchIndexName(), questionClusterId)
                .retrieve()
                // 404 表示文档本来就不存在，属于幂等成功，这里不抛异常
                .onStatus(status -> status.value() == 404, (request, resp) -> { })
                .toBodilessEntity();

        int statusCode = response.getStatusCode().value();
        if (statusCode == 404) {
            log.debug("FAQ 文档已不存在，questionClusterId={}", questionClusterId);
            return;
        }
        if (statusCode == 200 || statusCode == 204) {
            log.debug("FAQ 文档删除成功，questionClusterId={}，status={}", questionClusterId, statusCode);
            return;
        }
        log.warn("FAQ 文档删除返回非预期状态码，questionClusterId={}，status={}",
                questionClusterId, statusCode);
        throw new ServiceException("FAQ 搜索服务暂时不可用");
    }

    /**
     * 按标准问题搜索 FAQ 问题簇 ID，保留 Elasticsearch 相关度顺序。
     *
     * @param keyword  搜索关键词
     * @param limit    最大返回数
     * @param minScore 最低相关度
     * @return 按 ES 顺序去重的问题簇 ID
     */
    @SuppressWarnings("unchecked")
    public List<Long> searchFaqIds(String keyword, int limit, double minScore) {
        if (keyword == null || keyword.isBlank()) {
            return List.of();
        }

        Map<String, Object> response = restClient.post()
                .uri("/{indexName}/_search", kmpConfig.getFaqSearchIndexName())
                .contentType(MediaType.APPLICATION_JSON)
                .body(buildSearchRequest(keyword, limit, minScore))
                .retrieve()
                .body(Map.class);
        if (response == null) {
            return List.of();
        }

        Map<String, Object> hitsContainer = (Map<String, Object>) response.get("hits");
        if (hitsContainer == null) {
            return List.of();
        }
        List<Map<String, Object>> hits = (List<Map<String, Object>>) hitsContainer.get("hits");
        if (hits == null) {
            return List.of();
        }

        List<Long> questionClusterIds = new ArrayList<>(hits.size());
        for (Map<String, Object> hit : hits) {
            Map<String, Object> source = (Map<String, Object>) hit.get("_source");
            if (source == null) {
                continue;
            }
            // ES 会把没超过 int 范围的数字反序列化成 Integer，必须按 Number 取，不能强转 Long
            Object id = source.get(FIELD_CLUSTER_ID);
            if (!(id instanceof Number number)) {
                continue;
            }
            long clusterId = number.longValue();
            if (!questionClusterIds.contains(clusterId)) {
                questionClusterIds.add(clusterId);
            }
        }
        return questionClusterIds;
    }

    /**
     * 构造 FAQ 检索 DSL：按标准问题做 match 查询，限制返回条数与最低得分。
     */
    private Map<String, Object> buildSearchRequest(String keyword, int limit, double minScore) {
        Map<String, Object> matchOptions = new HashMap<>();
        matchOptions.put("query", keyword);

        Map<String, Object> request = new HashMap<>();
        request.put("size", limit);
        request.put("_source", List.of(FIELD_CLUSTER_ID));
        request.put("min_score", minScore);
        request.put("query", Map.of("match", Map.of(FIELD_STANDARD_QUESTION, matchOptions)));
        return request;
    }
}
