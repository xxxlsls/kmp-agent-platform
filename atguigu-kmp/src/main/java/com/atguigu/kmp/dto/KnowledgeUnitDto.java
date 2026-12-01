package com.atguigu.kmp.dto;

import lombok.Data;

@Data
public class KnowledgeUnitDto {

    private Long pageNum;
    private Long pageSize;
    private String knowledgeUnitName;
    private Long knowledgeGroupId;
}
