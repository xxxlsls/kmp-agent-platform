package com.atguigu.kmp.service;

import com.atguigu.kmp.entity.KnowledgeGroup;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.IService;

import java.util.List;

/**
 * 知识组业务接口。
 */
public interface KnowledgeGroupService extends IService<KnowledgeGroup> {

    /**
     * 分页查询未删除知识组。
     *
     * @param page           MyBatis-Plus 分页参数
     * @param knowledgeGroup 查询条件
     * @return 知识组分页数据
     */
    IPage<KnowledgeGroup> pageKnowledgeGroups(Page<KnowledgeGroup> page, KnowledgeGroup knowledgeGroup);

    /**
     * 新增知识组。
     *
     * @param knowledgeGroup 知识组信息
     * @return 是否新增成功
     */
    boolean addKnowledgeGroup(KnowledgeGroup knowledgeGroup);

    /**
     * 修改知识组（名称、说明、默认标志）。
     *
     * @param knowledgeGroup 知识组信息，必须携带 ID
     * @return 是否修改成功
     */
    boolean updateKnowledgeGroup(KnowledgeGroup knowledgeGroup);

    /**
     * 查询知识组详情。
     *
     * @param id 知识组 ID
     * @return 知识组详情
     */
    KnowledgeGroup getKnowledgeGroupDetail(Long id);

    /**
     * 查询未删除知识组的下拉选项，只返回 ID、名称和默认标志。
     *
     * @return 知识组选项列表
     */
    List<KnowledgeGroup> listKnowledgeGroupOptions();

    int myremoveById(Long id);
}
