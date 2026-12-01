package com.atguigu.kmp.dto;

import lombok.Data;

@Data
public class CreateQuestionClusterResult {

    //问题簇的id
    private Long id;
    //向量是否同步成功
    private  Boolean vectorSynced;

}
