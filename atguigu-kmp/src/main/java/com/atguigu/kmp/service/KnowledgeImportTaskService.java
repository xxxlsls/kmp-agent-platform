package com.atguigu.kmp.service;

import com.atguigu.kmp.entity.KnowledgeImportTask;
import com.baomidou.mybatisplus.spring.service.IService;
import com.ruoyi.common.core.page.TableDataInfo;

import java.util.Map;


/**
 * 知识导入任务业务接口。
 */
public interface KnowledgeImportTaskService extends IService<KnowledgeImportTask> {
    /**
     * 分页查询未删除的导入任务，按创建时间倒序。
     *
     * @param pageNum  页码
     * @param pageSize 每页条数
     * @return 分页数据
     */
    TableDataInfo getPageList(Long pageNum, Long pageSize);


    /**
     * 按文件 SHA-256 摘要检查是否已导入过。
     *
     * @param fileSha256 文件 SHA-256 小写十六进制摘要
     * @return duplicate 为是否已导入，已导入时附带
     * knowledgeUnitId、knowledgeUnitName
     */
    Map<String, Object> checkDuplicate(String fileSha256);

    /**
     *
     * 在文件对外上传前初始化平台任务，状态置为待上传。
     *
     * @param knowledgeImportTask 只使用 fileName和 knowledgeGroupId
     * @return 新生成的平台任务 ID
     */
    Long init(KnowledgeImportTask knowledgeImportTask);

    /**
     * 绑定掌柜智库返回的任务编号：仅当任务处于待上传且尚未绑定时允许。
     *
     * @param id                  平台任务 ID
     * @param knowledgeImportTask 含 externalTaskId 与 updateUserId
     * @return 绑定后的平台任务
     */
    KnowledgeImportTask bindExternalTask(Long id, KnowledgeImportTask knowledgeImportTask);

    /**
     * 轮询外部知识系统，同步处理中任务的终态。
     */
    void pollingImportStatus();
}
