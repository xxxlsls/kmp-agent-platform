package com.atguigu.kmp.mapper;

import com.atguigu.kmp.entity.KnowledgeQuestionCluster;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface KnowledgeQuestionClusterMapper extends BaseMapper<KnowledgeQuestionCluster> {
        //问题簇方法签名
    IPage<KnowledgeQuestionCluster> selectQuestionCluster(
            Page<KnowledgeQuestionCluster> page,
            @Param("query") KnowledgeQuestionCluster query
    );

    List<KnowledgeQuestionCluster> selectRecommendedFaqs(@Param("itemName") String itemName,
                                                         @Param("limit") int limit);
}

