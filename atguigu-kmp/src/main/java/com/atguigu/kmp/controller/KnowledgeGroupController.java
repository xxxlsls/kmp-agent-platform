package com.atguigu.kmp.controller;

import com.atguigu.kmp.entity.KnowledgeGroup;
import com.atguigu.kmp.service.KnowledgeGroupService;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ruoyi.common.constant.HttpStatus;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.page.PageDomain;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.common.core.page.TableSupport;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.Arrays;

@RestController
@RequestMapping("/kmp/knowledgeGroup")
public class KnowledgeGroupController extends BaseController {
    @Autowired
    private KnowledgeGroupService knowledgeGroupService;

    @GetMapping("/list")
    public TableDataInfo list(KnowledgeGroup knowledgeGroup) {
        //获取分页参数
        PageDomain pageDomain = TableSupport.buildPageRequest();
        //获取当前页
        int pageNum = pageDomain.getPageNum();
        //获取每页显示的条数
        int pageSize = pageDomain.getPageSize();

        //创建分页对象
        Page<KnowledgeGroup> page = new Page<>(pageNum, pageSize);

        //调用service层进行分页查询
        knowledgeGroupService.page(page, new QueryWrapper<>(knowledgeGroup));

        //返回分页数据
        TableDataInfo tableDataInfo = new TableDataInfo();
        tableDataInfo.setCode(HttpStatus.SUCCESS);
        tableDataInfo.setMsg("查询成功");
        tableDataInfo.setRows(page.getRecords());
        tableDataInfo.setTotal(page.getTotal());
        return tableDataInfo;
    }

    //查询未删除知识组的下拉选项
    @PreAuthorize("@ss.hasPermi('kmp:knowledgeGroup:list')")
    @GetMapping("/groupOptions")
    public AjaxResult groupOptions() {
        return success(knowledgeGroupService.listKnowledgeGroupOptions());
    }

    //根据id查询知识组详情
    @PreAuthorize("@ss.hasPermi('kmp:knowledgeGroup:query')")
    @GetMapping("/{id}")
    public AjaxResult getInfo(@Validated @PathVariable Long id) {
        return success(knowledgeGroupService.getById(id));
    }

    //新增知识组
    @PreAuthorize("@ss.hasPermi('kmp:knowledgeGroup:add')")
    @PostMapping
    public AjaxResult add(@Validated @RequestBody KnowledgeGroup knowledgeGroup) {
        if (!knowledgeGroupService.addKnowledgeGroup(knowledgeGroup)) {
            return AjaxResult.error("新增知识组失败");
        }
        // 自增主键已在 save 后回填到实体，返回给前端用于跳转到编辑页
        return AjaxResult.success(knowledgeGroup.getId());
    }

    //更新知识组
    @PreAuthorize("@ss.hasPermi('kmp:knowledgeGroup:edit')")
    @PutMapping
    public AjaxResult edit(@Validated @RequestBody KnowledgeGroup knowledgeGroup) {
        return toAjax(knowledgeGroupService.updateKnowledgeGroup(knowledgeGroup));
    }

    //根据id删除知识组
    @DeleteMapping("/{id}")
    public AjaxResult deleteById(@Validated @PathVariable Long id) {
        knowledgeGroupService.myremoveById(id);
        return AjaxResult.success("删除知识组成功");
    }

}
