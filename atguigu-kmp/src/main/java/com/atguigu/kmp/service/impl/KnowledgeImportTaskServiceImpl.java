package com.atguigu.kmp.service.impl;

import com.atguigu.kmp.config.KmpConfig;
import com.atguigu.kmp.constant.KnowledgeImportConstants;
import com.atguigu.kmp.constant.KnowledgeUnitConstants;
import com.atguigu.kmp.dto.ExternalKnowledgeTaskStatus;
import com.atguigu.kmp.entity.KnowledgeImportTask;
import com.atguigu.kmp.entity.KnowledgeUnit;
import com.atguigu.kmp.mapper.KnowledgeImportTaskMapper;
import com.atguigu.kmp.service.KnowledgeImportTaskService;
import com.atguigu.kmp.service.KnowledgeUnitService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.StringUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 知识导入任务业务实现。
 */
@Service
@Slf4j
public class KnowledgeImportTaskServiceImpl extends ServiceImpl<KnowledgeImportTaskMapper, KnowledgeImportTask>
        implements KnowledgeImportTaskService {

    @Autowired
    private KnowledgeUnitService knowledgeUnitService;

    @Qualifier("knowledgeSystemRestClient")
    @Autowired
    private RestClient restClient;

    @Autowired
    private KmpConfig kmpConfig;

    @Autowired
    private ObjectMapper objectMapper;

    /**
     * 分页查询未删除的导入任务。
     */
    @Override
    public TableDataInfo getPageList(Long pageNum, Long pageSize) {
        // 创建分页对象
        Page<KnowledgeImportTask> page = new Page<>(pageNum, pageSize);
        // 分页，按创建时间倒序
        List<KnowledgeImportTask> records = baseMapper.selectList(page, new LambdaQueryWrapper<KnowledgeImportTask>()
                .orderByDesc(KnowledgeImportTask::getCreateTime));
        return new TableDataInfo(records, page.getTotal());
    }

    /**
     * 按文件摘要查知识单元：查到即视为重复导入。
     * 逻辑删除由实体的 @TableLogic 自动过滤，已删除的单元不参与判重。
     */
    @Override
    public Map<String, Object> checkDuplicate(String fileSha256) {
        if (!StringUtils.hasText(fileSha256)
                || !KnowledgeUnitConstants.SHA256_PATTERN.matcher(fileSha256).matches()) {
            throw new ServiceException("文件摘要格式不正确");
        }
        // 第二个参数 false：历史数据若有重复摘要也不抛 TooManyResultsException，取第一条即可
        KnowledgeUnit knowledgeUnit = knowledgeUnitService.getOne(
                new LambdaQueryWrapper<KnowledgeUnit>()
                        .eq(KnowledgeUnit::getFileSha256, fileSha256),
                false);

        Map<String, Object> result = new HashMap<>();
        if (knowledgeUnit == null) {
            result.put("duplicate", false);
            return result;
        }
        result.put("duplicate", true);
        result.put("knowledgeUnitId", knowledgeUnit.getId());
        result.put("knowledgeUnitName", knowledgeUnit.getKnowledgeUnitName());
        return result;
    }

    /**
     * 初始化平台导入任务：状态置为待上传后入库，返回自增主键。
     */
    @Override
    public Long init(KnowledgeImportTask knowledgeImportTask) {
        knowledgeImportTask.setTaskStatus(KnowledgeImportConstants.TASK_STATUS_PENDING);
        baseMapper.insert(knowledgeImportTask);
        return knowledgeImportTask.getId();
    }


    /**
     * 绑定外部任务编号并把状态推进到处理中。
     * 用条件更新兜住重复绑定：只有待上传(PENDING)且外部编号为空的记录才允许更新。
     */
    @Override
    public KnowledgeImportTask bindExternalTask(Long id, KnowledgeImportTask knowledgeImportTask) {
        if (!StringUtils.hasText(knowledgeImportTask.getExternalTaskId())) {
            throw new ServiceException("外部任务编号不能为空");
        }
        boolean updated = this.lambdaUpdate()
                .set(KnowledgeImportTask::getExternalTaskId, knowledgeImportTask.getExternalTaskId())
                .set(KnowledgeImportTask::getTaskStatus, KnowledgeImportConstants.TASK_STATUS_PROCESSING)
                .set(KnowledgeImportTask::getUpdateUserId, knowledgeImportTask.getUpdateUserId())
                .set(KnowledgeImportTask::getUpdateTime, LocalDateTime.now())
                .eq(KnowledgeImportTask::getId, id)
                .eq(KnowledgeImportTask::getTaskStatus, KnowledgeImportConstants.TASK_STATUS_PENDING)
                .isNull(KnowledgeImportTask::getExternalTaskId)
                .update();
        if (!updated) {
            throw new ServiceException("当前任务状态不允许绑定，或已绑定过外部任务");
        }
        // 返回库里的最新记录，而不是请求体：请求体里没有 id、状态、创建人等字段
        return this.getById(id);
    }

    /**
     * 轮询处理中的任务：每次最多取 batchSize 条，逐条同步；
     * 单条失败只记日志，不影响同批次其它任务。
     */
    @Override
    public void pollingImportStatus() {
        List<KnowledgeImportTask> tasks = lambdaQuery()
                .eq(KnowledgeImportTask::getTaskStatus, KnowledgeImportConstants.TASK_STATUS_PROCESSING)
                .isNotNull(KnowledgeImportTask::getExternalTaskId)
                .orderByAsc(KnowledgeImportTask::getUpdateTime)
                .last("limit " + kmpConfig.getKnowledgeImportBatchSize())
                .list();
        for (KnowledgeImportTask task : tasks) {
            try {
                syncTaskStatus(task);
            } catch (Exception e) {
                // 网络抖动或外部服务异常：保持"处理中"，下一轮自动重试
                log.error("同步导入任务状态失败，taskId={}, externalTaskId={}",
                        task.getId(), task.getExternalTaskId(), e);
            }
        }
    }

    /**
     * 调用外部接口查询单个任务状态，并按状态流转。
     */
    private void syncTaskStatus(KnowledgeImportTask task) throws Exception {
        ExternalKnowledgeTaskStatus status = restClient.get()
                .uri("/status/{task_id}", task.getExternalTaskId())
                .retrieve()
                .body(ExternalKnowledgeTaskStatus.class);
        if (status == null || status.getStatus() == null) {
            log.warn("外部任务返回状态为空，taskId={}", task.getId());
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        switch (status.getStatus()) {
            case "completed" -> completeTask(task, status, now);
            case "failed" -> failTask(task, status, now, "外部处理失败");
            default -> updateProcessing(task, status, now);
        }
    }

    /**
     * 导入成功：先向知识单元表建档，再把任务推进到成功终态。
     */
    private void completeTask(KnowledgeImportTask task, ExternalKnowledgeTaskStatus status,
                              LocalDateTime now) throws Exception {
        ExternalKnowledgeTaskStatus.Result result = status.getResult();
        if (result == null) {
            failTask(task, status, now, "外部任务已完成但缺少建档信息");
            return;
        }
        KnowledgeUnit unit = new KnowledgeUnit();
        unit.setDocumentId(result.getDocumentId());
        unit.setKnowledgeGroupId(task.getKnowledgeGroupId());
        unit.setKnowledgeUnitName(result.getItemName());
        unit.setOriginalFileName(task.getFileName());
        unit.setOriginalFileDownloadUrl(result.getOriginalFileDownloadUrl());
        unit.setFileSha256(result.getFileSha256());
        unit.setTotalTextLength(result.getTotalTextLength());
        unit.setChunkCount(result.getChunkCount());
        unit.setCreateUserId(task.getCreateUserId());
        unit.setCreateTime(now);
        knowledgeUnitService.save(unit);

        lambdaUpdate()
                .set(KnowledgeImportTask::getTaskStatus, KnowledgeImportConstants.TASK_STATUS_SUCCESS)
                .set(KnowledgeImportTask::getKnowledgeUnitId, unit.getId())
                .set(KnowledgeImportTask::getFinishTime, now)
                .set(KnowledgeImportTask::getUpdateTime, now)
                .set(KnowledgeImportTask::getTaskInfo, objectMapper.writeValueAsString(status))
                .set(KnowledgeImportTask::getDurationMs,
                        task.getCreateTime() == null
                                ? null
                                : Duration.between(task.getCreateTime(), now).toMillis())
                .eq(KnowledgeImportTask::getId, task.getId())
                .update();
    }

    /**
     * 导入失败：记录失败原因与完成时间。
     */
    private void failTask(KnowledgeImportTask task, ExternalKnowledgeTaskStatus status,
                          LocalDateTime now, String reason) throws Exception {
        lambdaUpdate()
                .set(KnowledgeImportTask::getTaskStatus, KnowledgeImportConstants.TASK_STATUS_FAILED)
                .set(KnowledgeImportTask::getFinishTime, now)
                .set(KnowledgeImportTask::getUpdateTime, now)
                .set(KnowledgeImportTask::getFailureReason, reason)
                .set(KnowledgeImportTask::getTaskInfo, objectMapper.writeValueAsString(status))
                .eq(KnowledgeImportTask::getId, task.getId())
                .update();
    }

    /**
     * 仍在处理中：刷新外部任务信息与更新时间，等待下一轮轮询。
     */
    private void updateProcessing(KnowledgeImportTask task, ExternalKnowledgeTaskStatus status,
                                  LocalDateTime now) throws Exception {
        lambdaUpdate()
                .set(KnowledgeImportTask::getUpdateTime, now)
                .set(KnowledgeImportTask::getTaskInfo, objectMapper.writeValueAsString(status))
                .eq(KnowledgeImportTask::getId, task.getId())
                .update();
    }
}
