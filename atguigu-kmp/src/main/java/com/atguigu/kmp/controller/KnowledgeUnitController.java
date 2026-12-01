package com.atguigu.kmp.controller;


import com.atguigu.kmp.dto.KnowledgeChunk;
import com.atguigu.kmp.dto.KnowledgeChunkPageResponse;
import com.atguigu.kmp.dto.KnowledgeUnitDto;
import com.atguigu.kmp.entity.KnowledgeUnit;
import com.atguigu.kmp.service.KnowledgeUnitService;
import com.ruoyi.common.annotation.Log;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.common.enums.BusinessType;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/kmp/knowledgeUnit")
public class KnowledgeUnitController extends BaseController {

    @Autowired
    private KnowledgeUnitService knowledgeUnitService;

    /**
     * 知识单元管理分页设置及分页查询
     *
     * @param knowledgeUnitDto 知识单元
     */
    @PreAuthorize("@ss.hasPermi('kmp:knowledgeUnit:list')")
    @GetMapping("/list")
    public TableDataInfo limitPage(KnowledgeUnitDto knowledgeUnitDto) {

        return knowledgeUnitService.getPageList(knowledgeUnitDto);
    }

    //查询知识单元详情
    @PreAuthorize("@ss.hasPermi('kmp:knowledgeUnit:query')")
    @GetMapping("/{id}")
    public KnowledgeUnit getKnowledgeUnitById(@PathVariable Long id) {

        return knowledgeUnitService.getbyKnowledgeUnitId(id);
    }

    // 修改知识单元基础信息
    @PreAuthorize("@ss.hasPermi('kmp:knowledgeUnit:edit')")
    @PutMapping
    public AjaxResult update(@Validated(KnowledgeUnit.Edit.class) @RequestBody KnowledgeUnit knowledgeUnit) {
        if (!knowledgeUnitService.updateKnowledgeUnit(knowledgeUnit)) {
            return AjaxResult.error("修改知识单元失败");
        }
        return AjaxResult.success("修改知识单元成功");
    }

    /**
     * 删除知识单元（逻辑删除）
     *
     * @param id 知识单元 ID
     */
    @PreAuthorize("@ss.hasPermi('kmp:knowledgeUnit:remove')")
    @DeleteMapping("/{id}")
    public AjaxResult delete(@PathVariable Long id) {
        if (!knowledgeUnitService.deleteKnowledgeUnit(id)) {
            return AjaxResult.error("删除知识单元失败");
        }
        return AjaxResult.success("删除知识单元成功");
    }

    // ==================== 外部知识库切片 ====================

    /**
     * 分页查询外部切片。
     *
     * @param id       知识单元 ID
     * @param pageNum  页码
     * @param pageSize 每页数量
     * @return 切片和权威统计
     */
    @PreAuthorize("@ss.hasPermi('kmp:knowledgeUnit:query')")
    @GetMapping("/{id}/chunks")
    public AjaxResult listChunks(@PathVariable Long id,
                                 @RequestParam(defaultValue = "1") Long pageNum,
                                 @RequestParam(defaultValue = "10") Long pageSize) {
        KnowledgeChunkPageResponse result = knowledgeUnitService.pageChunks(id, pageNum, pageSize, this.getUserId());
        return AjaxResult.success(result);
    }

    /**
     * 新增单个外部切片。
     *
     * @param id    知识单元 ID
     * @param chunk 切片内容
     * @return 新切片及权威统计
     */
    @PreAuthorize("@ss.hasPermi('kmp:knowledgeUnit:add')")
    @Log(title = "知识单元切片", businessType = BusinessType.INSERT)
    @PostMapping("/{id}/chunks")
    public AjaxResult addChunk(@PathVariable Long id, @RequestBody KnowledgeChunk chunk) {
        return AjaxResult.success("新增切片成功",
                knowledgeUnitService.saveChunk(id, null, chunk, this.getUserId()));
    }

    /**
     * 完整替换单个外部切片的顺序和内容。
     *
     * @param id      知识单元 ID
     * @param chunkId 切片字符串 ID
     * @param chunk   切片内容
     * @return 修改后切片及权威统计
     */
    @PreAuthorize("@ss.hasPermi('kmp:knowledgeUnit:edit')")
    @Log(title = "知识单元切片", businessType = BusinessType.UPDATE)
    @PutMapping("/{id}/chunks/{chunkId}")
    public AjaxResult editChunk(@PathVariable Long id, @PathVariable String chunkId,
                                @RequestBody KnowledgeChunk chunk) {
        return AjaxResult.success("修改切片成功",
                knowledgeUnitService.saveChunk(id, chunkId, chunk, this.getUserId()));
    }

    /**
     * 删除单个外部切片。
     *
     * @param id      知识单元 ID
     * @param chunkId 切片字符串 ID
     * @return 删除后权威统计
     */
    @PreAuthorize("@ss.hasPermi('kmp:knowledgeUnit:remove')")
    @Log(title = "知识单元切片", businessType = BusinessType.DELETE)
    @DeleteMapping("/{id}/chunks/{chunkId}")
    public AjaxResult removeChunk(@PathVariable Long id, @PathVariable String chunkId) {
        return AjaxResult.success("删除切片成功",
                knowledgeUnitService.removeChunk(id, chunkId, this.getUserId()));
    }
}
