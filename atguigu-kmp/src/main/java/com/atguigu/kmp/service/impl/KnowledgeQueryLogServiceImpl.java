package com.atguigu.kmp.service.impl;

import com.atguigu.kmp.constant.KnowledgeQueryConstants;
import com.atguigu.kmp.constant.KnowledgeQuestionClusterCheckConstants;
import com.atguigu.kmp.entity.KnowledgeQueryLog;
import com.atguigu.kmp.mapper.KnowledgeQueryLogMapper;
import com.atguigu.kmp.service.KnowledgeQueryLogService;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 知识查询日志服务实现。
 */
@Service
public class KnowledgeQueryLogServiceImpl
        extends ServiceImpl<KnowledgeQueryLogMapper, KnowledgeQueryLog>
        implements KnowledgeQueryLogService {

    @Override
    public List<KnowledgeQueryLog> listPending(LocalDateTime rangeStart, LocalDateTime rangeEnd, int limit) {
        return lambdaQuery()
                .eq(KnowledgeQueryLog::getClusterCheckStatus,
                        KnowledgeQuestionClusterCheckConstants.CHECK_PENDING)
                .eq(KnowledgeQueryLog::getQueryStatus,
                        KnowledgeQueryConstants.QUERY_STATUS_SUCCESS)
                .eq(KnowledgeQueryLog::getAnswerType,
                        KnowledgeQueryConstants.ANSWER_TYPE_NORMAL)
                .ge(KnowledgeQueryLog::getRequestStartTime, rangeStart)
                .lt(KnowledgeQueryLog::getRequestStartTime, rangeEnd)
                .isNotNull(KnowledgeQueryLog::getRewirttenQuery)
                .ne(KnowledgeQueryLog::getRewirttenQuery, "")
                .orderByAsc(KnowledgeQueryLog::getRequestStartTime)
                // limit 来自配置的 int，不存在注入风险
                .last("LIMIT " + limit)
                .list();
    }

    @Override
    public boolean markChecked(Long logId, Long questionClusterId) {
        return lambdaUpdate()
                .eq(KnowledgeQueryLog::getId, logId)
                // 带待检测条件：重复执行时只有第一次能更新成功
                .eq(KnowledgeQueryLog::getClusterCheckStatus,
                        KnowledgeQuestionClusterCheckConstants.CHECK_PENDING)
                .set(KnowledgeQueryLog::getClusterCheckStatus,
                        KnowledgeQuestionClusterCheckConstants.CHECK_COMPLETED)
                .set(KnowledgeQueryLog::getQuestionClusterId, questionClusterId)
                .set(KnowledgeQueryLog::getUpdateTime, LocalDateTime.now())
                .update();
    }

    @Override
    public boolean markSkipped(Long logId) {
        return lambdaUpdate()
                .eq(KnowledgeQueryLog::getId, logId)
                .eq(KnowledgeQueryLog::getClusterCheckStatus,
                        KnowledgeQuestionClusterCheckConstants.CHECK_PENDING)
                .set(KnowledgeQueryLog::getClusterCheckStatus,
                        KnowledgeQuestionClusterCheckConstants.CHECK_SKIPPED)
                .set(KnowledgeQueryLog::getUpdateTime, LocalDateTime.now())
                .update();
    }
}
