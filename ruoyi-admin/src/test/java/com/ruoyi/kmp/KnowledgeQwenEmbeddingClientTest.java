package com.ruoyi.kmp;

import com.atguigu.kmp.client.KnowledgeQwenEmbeddingClient;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;


@SpringBootTest
class KnowledgeQwenEmbeddingClientTest
{

    @Autowired
    private KnowledgeQwenEmbeddingClient client;

    @Test
    public void embedReturnsDenseVector()
    {
        float[] vector = client.embed("你好");
        System.out.println("===============================================================================");
        System.out.println(vector.clone());
    }
}
