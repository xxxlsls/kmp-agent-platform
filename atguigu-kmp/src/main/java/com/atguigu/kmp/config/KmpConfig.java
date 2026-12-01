package com.atguigu.kmp.config;


import lombok.Data;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.web.client.RestClient;

import java.time.Duration;

/**
 * KMP
 * 模块配置：读取导入轮询与外部知识系统参数，并提供
 * RestClient。
 */
@Configuration
@Data
@EnableScheduling
public class KmpConfig {
    @Value("${kmp.knowledge-import.poll-interval-ms:5000}")
    private long knowledgeImportPollIntervalMs;


    @Value("${kmp.knowledge-import.batch-size:100}")
    private int knowledgeImportBatchSize;

    @Value("${kmp.knowledge-system.base-url}")
    private String knowledgeSystemBaseUrl;

    @Value("${kmp.knowledge-system.connect-timeout:3s}")
    private Duration knowledgeSystemConnectTimeout;


    @Value("${kmp.knowledge-system.read-timeout:30s}")
    private Duration knowledgeSystemReadTimeout;

    @Bean("knowledgeSystemRestClient")
    public RestClient knowledgeSystemRestClient() {
        SimpleClientHttpRequestFactory factory =
                new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(knowledgeSystemConnectTimeout);

        factory.setReadTimeout(knowledgeSystemReadTimeout);
        return RestClient.builder()
                .requestFactory(factory)
                .baseUrl(knowledgeSystemBaseUrl)
                .build();
    }


    @Value("${kmp.qwen.base-url}")
    private String qwenBaseUrl;

    /**
     * 百炼 REST 客户端统一使用五秒连接、二十秒读取超时。
     *
     * @return 独立 RestClient Builder
     */
    @Bean("qwenRestClient")
    public RestClient qwenRestClient() {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(10));
        requestFactory.setReadTimeout(Duration.ofSeconds(30));

        return RestClient
                .builder()
                .requestFactory(requestFactory)
                .baseUrl(qwenBaseUrl)
                .build();
    }


    /**
     * FAQ Elasticsearch 基础地址。
     */
    @Value("${kmp.faq-search.base-url}")
    private String faqSearchBaseUrl;

    /**
     * FAQ Elasticsearch 索引名称。
     */
    @Value("${kmp.faq-search.index-name}")
    private String faqSearchIndexName;

    /**
     * FAQ Elasticsearch HTTP 连接超时。
     */
    @Value("${kmp.faq-search.connect-timeout}")
    private Duration faqSearchConnectTimeout;

    /**
     * FAQ Elasticsearch HTTP 读取超时。
     */
    @Value("${kmp.faq-search.read-timeout}")
    private Duration faqSearchReadTimeout;


    /**
     * 创建 FAQ Elasticsearch 客户端。
     *
     * @return FAQ 搜索 RestClient
     */
    @Bean("faqSearchRestClient")
    public RestClient faqSearchRestClient() {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(faqSearchConnectTimeout);
        requestFactory.setReadTimeout(faqSearchReadTimeout);

        return RestClient
                .builder()
                .requestFactory(requestFactory)
                .baseUrl(faqSearchBaseUrl)
                .build();
    }
}