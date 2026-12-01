package com.atguigu.kmp.controller;

import com.atguigu.kmp.entity.KnowledgeImportTask;
import com.atguigu.kmp.service.KnowledgeImportTaskService;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.page.TableDataInfo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * 知识导入任务控制器。
 */
@RestController
@RequestMapping("/kmp/knowledgeImportTask")
public class KnowledgeImportTaskController extends BaseController {

    @Autowired
    private KnowledgeImportTaskService knowledgeImportTaskService;

    /**
     * 分页查询未删除的导入任务
     *
     * @param pageNum  页码
     * @param pageSize 每页条数
     */
    @PreAuthorize("@ss.hasPermi('kmp:knowledgeImport:list')")
    @GetMapping("/list")
    public TableDataInfo getPageList(@RequestParam Long pageNum, @RequestParam Long pageSize) {
        return knowledgeImportTaskService.getPageList(pageNum, pageSize);
    }

    /**
     * 文件摘要重复检查
     *
     * @param fileSha256 文件 SHA-256 小写十六进制摘要
     */
    @PreAuthorize("@ss.hasPermi('kmp:knowledgeImport:list')")
    @GetMapping("/duplicate-check")
    public AjaxResult checkDuplicate(@RequestParam String fileSha256) {
        return AjaxResult.success(knowledgeImportTaskService.checkDuplicate(fileSha256));
    }

    /**
     * 在后续处理开始前创建一条待上传任务
     */
    @PreAuthorize("@ss.hasPermi('kmp:knowledgeImport:import')")
    @PostMapping("/init")
    public AjaxResult createTask(@RequestBody KnowledgeImportTask knowledgeImportTask) {
        knowledgeImportTask.setCreateUserId(getUserId());
        return AjaxResult.success(knowledgeImportTaskService.init(knowledgeImportTask));
    }


    /**
     * 绑定掌柜智库返回的任务编号
     *
     * @param id                  平台任务 ID
     * @param knowledgeImportTask 请求体，只用 externalTaskId
     */
    @PreAuthorize("@ss.hasPermi('kmp:knowledgeImport:import')")
    @PutMapping("/{id}/external-task")
    public AjaxResult bindExternalTask(@PathVariable Long id,
                                       @RequestBody KnowledgeImportTask knowledgeImportTask) {
        knowledgeImportTask.setUpdateUserId(getUserId());
        return AjaxResult.success(
                knowledgeImportTaskService.bindExternalTask(id, knowledgeImportTask));
    }

}
