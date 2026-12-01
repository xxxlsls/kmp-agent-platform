package com.atguigu.kmp.controller;

import com.atguigu.kmp.entity.KnowledgeQuerySession;
import com.atguigu.kmp.service.KnowledgeQuerySessionService;
import com.baomidou.mybatisplus.core.metadata.IPage;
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


@RestController
@RequestMapping("/kmp/knowledgeQuerySession")
public class KnowledgeQuerySessionController extends BaseController {

    @Autowired
    private KnowledgeQuerySessionService knowledgeQuerySessionService;

    /**
     * 分页查询当前用户的知识查询会话。
     *
     * @param query 查询条件，仅 sessionTitle 参与模糊过滤
     * @return 若依分页响应
     */
    @PreAuthorize("@ss.hasPermi('kmp:knowledgeQuery:query')")
    @GetMapping("/list")
    public TableDataInfo listPage(KnowledgeQuerySession query) {

        PageDomain pageDomain = TableSupport.buildPageRequest();
        Page<KnowledgeQuerySession> page = new Page<>(pageDomain.getPageNum(), pageDomain.getPageSize());
        IPage<KnowledgeQuerySession> pageList = knowledgeQuerySessionService.getPageList(page, query);

        TableDataInfo tableDataInfo = new TableDataInfo();
        tableDataInfo.setCode(HttpStatus.SUCCESS);
        tableDataInfo.setMsg("查询成功");
        tableDataInfo.setRows(pageList.getRecords());
        tableDataInfo.setTotal(pageList.getTotal());
        return tableDataInfo;
    }

    /**
     * 为当前用户创建会话索引
     */
    @PreAuthorize("@ss.hasPermi('kmp:knowledgeQuery:query')")
    @PostMapping
    public AjaxResult createSessionIndex(@Validated @RequestBody KnowledgeQuerySession session) {
        KnowledgeQuerySession created = knowledgeQuerySessionService.createSessionIndex(session.getSessionTitle());
        // 前端约定 data 直接就是会话 ID，不再包一层对象
        return AjaxResult.success(created.getId());
    }

    /**
     * 删除会话索引
     * @param id 会话ID
     * @return
     */
    @PreAuthorize("@ss.hasPermi('kmp:knowledgeQuery:query')")
    @DeleteMapping("/{id}")
    public AjaxResult deleteSession(@PathVariable Long id) {
        knowledgeQuerySessionService.removeSessionIndex(id);
        return AjaxResult.success("删除成功");
    }

    /**
     * 清除当前用户的全部会话
     *
     * @return data 为 boolean，表示是否清理到了会话
     */
    @PreAuthorize("@ss.hasPermi('kmp:knowledgeQuery:query')")
    @DeleteMapping("/all")
    public AjaxResult deleteAllSessions() {
        return AjaxResult.success(knowledgeQuerySessionService.removeAllSessions());
    }
}
