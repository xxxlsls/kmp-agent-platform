package com.atguigu.kmp.controller;


import com.atguigu.kmp.dto.CreateQuestionClusterResult;
import com.atguigu.kmp.dto.KnowledgeFaqModels;
import com.atguigu.kmp.entity.KnowledgeQuestionCluster;
import com.atguigu.kmp.service.KnowledgeQuestionClusterService;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ruoyi.common.annotation.Log;
import com.ruoyi.common.constant.HttpStatus;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.common.enums.BusinessType;
import jakarta.validation.constraints.Positive;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/kmp/questionCluster")
public class KnowledgeQuestionClusterController extends BaseController {

    @Autowired
    private KnowledgeQuestionClusterService knowledgeQuestionClusterService;

    /**
     * 分页查询问题簇
     *
     * @param query
     * @param pageNum
     * @param pageSize
     * @return
     */
    @PreAuthorize("@ss.hasPermi('kmp:questionCluster:list')")
    @GetMapping("/list")
    public TableDataInfo listPage(KnowledgeQuestionCluster query,
                                  @RequestParam(value = "pageNum", defaultValue = "1") Integer pageNum,
                                  @RequestParam(value = "pageSize", defaultValue = "10") Integer pageSize) {
        Page<KnowledgeQuestionCluster> page = new Page<>(pageNum, pageSize);
        IPage<KnowledgeQuestionCluster> cluster = knowledgeQuestionClusterService.selectQuestionCluster(page, query);
        TableDataInfo res = new TableDataInfo(cluster.getRecords(), cluster.getTotal());
        res.setCode(HttpStatus.SUCCESS);
        res.setMsg("查询成功");
        return res;
    }

    /**
     * GET /kmp/questionCluster/{id}：查询问题簇详情。
     *
     * @param id 问题簇 ID
     * @return 问题簇详情
     */
    @PreAuthorize("@ss.hasPermi('kmp:questionCluster:query')")
    @Validated
    @GetMapping("/{id}")
    public AjaxResult getInfo(@PathVariable @Positive(message = "问题簇 ID 不正确") Long id) {
        return AjaxResult.success(knowledgeQuestionClusterService.getQuestionClusterDetail(id));
    }

    @PreAuthorize("@ss.hasPermi('kmp:questionCluster:add')")
    @PostMapping
    public AjaxResult add(@Validated @RequestBody KnowledgeQuestionCluster cluster) {
        CreateQuestionClusterResult added = knowledgeQuestionClusterService.addQuestionCluster(cluster);
        return AjaxResult.success(added);
    }

    /**
     * PUT /kmp/questionCluster：编辑问题簇的可编辑字段。
     *
     * @param cluster 可编辑字段及 ID
     * @return 操作结果
     */
    @PreAuthorize("@ss.hasPermi('kmp:questionCluster:edit')")
    @Log(title = "问题簇", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@Validated @RequestBody KnowledgeQuestionCluster cluster) {
        knowledgeQuestionClusterService.updateQuestionCluster(cluster);
        return AjaxResult.success();
    }

    /**
     * DELETE /kmp/questionCluster/{id}：删除未发布的问题簇。
     *
     * @param id 问题簇 ID
     * @return 操作结果
     */
    @PreAuthorize("@ss.hasPermi('kmp:questionCluster:remove')")
    @Log(title = "问题簇", businessType = BusinessType.DELETE)
    @DeleteMapping("/{id}")
    public AjaxResult remove(@PathVariable @Positive(message = "问题簇 ID 不正确") Long id) {
        knowledgeQuestionClusterService.removeQuestionCluster(id);
        return AjaxResult.success();
    }


    /**
     * 发布FAQ
     *
     * @param id
     * @return
     */
    @PreAuthorize("@ss.hasPermi('kmp:questionCluster:publish')")
    @Log(title = "问题簇发布", businessType = BusinessType.UPDATE)
    @PostMapping("/{id}/publish")
    public AjaxResult publishFaq(@PathVariable @Positive(message = "问题簇ID不正确") Long id) {
        knowledgeQuestionClusterService.publishQuestionCluster(id);
        return AjaxResult.success();
    }

    /**
     * POST /kmp/questionCluster/{id}/unpublish：取消发布问题簇。
     *
     * @param id 问题簇 ID
     * @return 操作结果
     */
    @PreAuthorize("@ss.hasPermi('kmp:questionCluster:unpublish')")
    @Log(title = "问题簇取消发布", businessType = BusinessType.UPDATE)
    @PostMapping("/{id}/unpublish")
    public AjaxResult unpublish(@PathVariable @Positive(message = "问题簇 ID 不正确") Long id) {
        knowledgeQuestionClusterService.unpublishQuestionCluster(id);
        return AjaxResult.success();
    }


    /**
     * GET /kmp/questionCluster/faq/recommendations：查询当前知识单元的热门 FAQ。
     *
     * @param itemName 外部知识库识别的知识单元名称
     * @return FAQ 列表（不包含答案）
     */
    @PreAuthorize("@ss.hasPermi('kmp:knowledgeQuery:query')")
    @GetMapping("/faq/recommendations")
    public AjaxResult recommendFaqs(@RequestParam(required = false) String itemName) {
        List<KnowledgeFaqModels.KnowledgeFaqItem> faqItems = knowledgeQuestionClusterService.listRecommendedFaqs(itemName);
        return AjaxResult.success(faqItems);
    }

    /**
     * GET /kmp/questionCluster/faq/suggestions：查询 FAQ 输入联想。
     *
     * @param keyword 用户当前输入内容
     * @return 不包含答案的 FAQ 列表
     */
    @PreAuthorize("@ss.hasPermi('kmp:knowledgeQuery:query')")
    @GetMapping("/faq/suggestions")
    public AjaxResult suggestFaqs(@RequestParam(required = false) String keyword) {
        return AjaxResult.success(knowledgeQuestionClusterService.listSuggestedFaqs(keyword));
    }

    /**
     * POST /kmp/questionCluster/faq/{id}/answer：点选 FAQ 获取标准答案。
     *
     * @param id      FAQ ID
     * @param request 幂等请求 ID
     * @return 带答案的 FAQ
     */
    @PreAuthorize("@ss.hasPermi('kmp:knowledgeQuery:query')")
    @PostMapping("/faq/{id}/answer")
    public AjaxResult faqAnswer(@PathVariable @Positive(message = "FAQ ID 不正确") Long id,
                                @Validated @RequestBody KnowledgeFaqModels.KnowledgeFaqAnswerRequest request) {
        return AjaxResult.success(
                knowledgeQuestionClusterService.getFaqAnswer(id, request.getRequestId()));
    }
}
