package com.atguigu.kmp.service;

import com.atguigu.kmp.entity.KnowledgeQuestionClusterCheckTask;
import com.baomidou.mybatisplus.spring.service.IService;

import java.time.LocalDateTime;

/**
 * 问题簇检测批次任务服务。
 */
public interface KnowledgeQuestionClusterCheckTaskService extends IService<KnowledgeQuestionClusterCheckTask> {

    /**
     * 创建 Quartz 上一自然小时批次，不提交异步队列。
     * 由 Quartz 工作线程自己调用 executeTask 执行。
     *
     * @param triggerTime 触发时刻
     * @return 任务 ID
     */
    Long createHourlyTask(LocalDateTime triggerTime);

    /**
     * 创建截止当前时刻的待检测问题批次，并异步提交到线程池。
     *
     * @param userId 触发人
     * @return 任务 ID
     */
    Long createManualTask(Long userId);

    /**
     * 在当前线程串行执行指定待执行任务。
     *
     * @param taskId 任务 ID
     */
    void executeTask(Long taskId);
}
