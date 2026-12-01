package com.atguigu.kmp.service;

import com.atguigu.kmp.dto.KnowledgeChunk;
import com.atguigu.kmp.dto.KnowledgeChunkPageResponse;
import com.atguigu.kmp.dto.KnowledgeUnitDto;
import com.atguigu.kmp.entity.KnowledgeUnit;
import com.baomidou.mybatisplus.spring.service.IService;
import com.ruoyi.common.core.page.TableDataInfo;

/**
 * 知识单元业务接口。
 */
public interface KnowledgeUnitService extends IService<KnowledgeUnit> {

    /**
     * 按名称和所属知识组条件分页查询未删除的知识单元。
     *
     * @param knowledgeUnitDto 分页与查询条件
     * @return 分页数据
     */
    TableDataInfo getPageList(KnowledgeUnitDto knowledgeUnitDto);


    /**
     * 按知识单元id查询知识单元详情
     * @param id 知识单元id
     * @return 知识单元详情
     */
    KnowledgeUnit getbyKnowledgeUnitId(Long id);

    /**
     * 修改知识单元名称与所属知识组，其余字段由后端维护。
     *
     * @param knowledgeUnit 待修改的知识单元，只使用其中的 id、名称、所属知识组
     * @return 是否更新成功
     */
    boolean updateKnowledgeUnit(KnowledgeUnit knowledgeUnit);

    /**
     * 先清理外部知识系统中的文档切片，再逻辑删除知识单元。
     *
     * @param id 知识单元 ID
     * @return 是否删除成功
     */
    boolean deleteKnowledgeUnit(Long id);

    /**
     * 分页查询外部切片并修复本地统计快照。
     *
     * @param id       知识单元 ID
     * @param pageNum  页码
     * @param pageSize 每页数量
     * @param userId   当前用户 ID
     * @return 切片分页数据
     */
    KnowledgeChunkPageResponse pageChunks(Long id, long pageNum, long pageSize, Long userId);

    /**
     * 新增或完整替换单个外部切片的顺序和内容。
     *
     * @param id      知识单元 ID
     * @param chunkId 切片 ID，新增时为 null
     * @param chunk   切片请求
     * @param userId  当前用户 ID
     * @return 外部服务权威结果
     */
    KnowledgeChunk saveChunk(Long id, String chunkId, KnowledgeChunk chunk, Long userId);

    /**
     * 删除单个外部切片。
     *
     * @param id      知识单元 ID
     * @param chunkId 切片 ID
     * @param userId  当前用户 ID
     * @return 删除后权威统计
     */
    KnowledgeChunk removeChunk(Long id, String chunkId, Long userId);
}
