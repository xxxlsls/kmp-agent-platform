package com.atguigu.kmp.task;

import com.atguigu.kmp.service.KnowledgeImportTaskService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 知识导入任务轮询：定时把外部处理中的任务状态同步
 * 回来。
 */
//@Component
public class KnowledgeImportPollingTask {
//    @Autowired
    private KnowledgeImportTaskService knowledgeImportTaskService;
    /**
     * fixedDelay：上一次执行结束后再等指定毫秒数，
     避免任务重叠加。
     */
    @Scheduled(fixedDelayString = "#{@kmpConfig.knowledgeImportPollIntervalMs}")
    public void pollingImportStatus() {
        knowledgeImportTaskService.pollingImportStatus();
    }

}

