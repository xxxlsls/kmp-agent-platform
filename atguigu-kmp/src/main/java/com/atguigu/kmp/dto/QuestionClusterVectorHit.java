package com.atguigu.kmp.dto;

import lombok.Data;

/**
 * 向量召回命中的问题簇。
 */
@Data
public class QuestionClusterVectorHit {

    /** 命中的问题簇 ID。 */
    private Long questionClusterId;

    /** 余弦相似度，越接近 1 越相似。 */
    private double score;
}
