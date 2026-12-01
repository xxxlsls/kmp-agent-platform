package com.atguigu.kmp.service.impl;

import com.atguigu.kmp.client.KnowledgeQuestionSemanticClient;
import com.atguigu.kmp.client.KnowledgeQwenEmbeddingClient;
import com.atguigu.kmp.constant.KnowledgeQuestionClusterCheckConstants;
import com.atguigu.kmp.constant.QuestionClusterConstants;
import com.atguigu.kmp.dto.CreateQuestionClusterResult;
import com.atguigu.kmp.dto.KnowledgeRecentQuestion;
import com.atguigu.kmp.dto.QuestionClusterVectorHit;
import com.atguigu.kmp.entity.KnowledgeQueryLog;
import com.atguigu.kmp.entity.KnowledgeQuestionCluster;
import com.atguigu.kmp.entity.KnowledgeQuestionClusterCheckTask;
import com.atguigu.kmp.entity.KnowledgeUnit;
import com.atguigu.kmp.mapper.KnowledgeQuestionClusterCheckTaskMapper;
import com.atguigu.kmp.service.KnowledgeQueryLogService;
import com.atguigu.kmp.service.KnowledgeQuestionClusterCheckTaskService;
import com.atguigu.kmp.service.KnowledgeQuestionClusterService;
import com.atguigu.kmp.service.KnowledgeQuestionClusterVectorService;
import com.atguigu.kmp.service.KnowledgeUnitService;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.ruoyi.common.exception.ServiceException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 问题簇检测批次任务实现。
 *
 * <p>注意：createManualTask 绝对不能加事务。它先插 PENDING 记录，再把任务扔进线程池，
 * worker 线程会立即 getById 读这条记录。如果插入还在未提交的事务里，worker 读到 null，
 * 任务会永久停留在 PENDING。</p>
 *
 * <p>检测流程：扫描窗口内待检测的正常回答 → 向量召回同知识单元下最相似的问题簇 →
 * 高分段直接关联、中分段交给千问二次确认、低分段新建簇 → 回写日志状态与批次统计。</p>
 */
@Slf4j
@Service
public class KnowledgeQuestionClusterCheckTaskServiceImpl
        extends ServiceImpl<KnowledgeQuestionClusterCheckTaskMapper, KnowledgeQuestionClusterCheckTask>
        implements KnowledgeQuestionClusterCheckTaskService {

    /** 业务时区：固定 Asia/Shanghai，避免容器时区不同导致"上一整点"算错。 */
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");

    /** Quartz 触发时没有登录用户，统一记为超级管理员。 */
    private static final long SYSTEM_OPERATOR_USER_ID = 1L;

    /** 单次从日志表取多少条待检测问题。 */
    @Value("${kmp.question-cluster-check.pending-count:5}")
    private int pendingCount;

    /** 向量召回候选条数。 */
    @Value("${kmp.question-cluster-check.candidate-top-k:10}")
    private int candidateTopK;

    /** 高于该分数直接认定为同一问题，不再调用大模型。 */
    @Value("${kmp.question-cluster-check.high-score:0.85}")
    private double highScore;

    /** 低于该分数直接新建簇；介于高低分之间才做语义确认。 */
    @Value("${kmp.question-cluster-check.medium-score:0.65}")
    private double mediumScore;

    @Autowired
    @Qualifier("questionClusterCheckExecutor")
    private ThreadPoolTaskExecutor taskExecutor;

    @Autowired
    private KnowledgeQueryLogService knowledgeQueryLogService;

    @Autowired
    private KnowledgeQuestionClusterService knowledgeQuestionClusterService;

    @Autowired
    private KnowledgeQuestionClusterVectorService knowledgeQuestionClusterVectorService;

    @Autowired
    private KnowledgeQwenEmbeddingClient knowledgeQwenEmbeddingClient;

    @Autowired
    private KnowledgeQuestionSemanticClient knowledgeQuestionSemanticClient;

    @Autowired
    private KnowledgeUnitService knowledgeUnitService;

    @Override
    public Long createHourlyTask(LocalDateTime triggerTime) {
        // 整点触发器可能带毫秒，先截断到小时
        LocalDateTime end = triggerTime.truncatedTo(ChronoUnit.HOURS);
        return saveTask(KnowledgeQuestionClusterCheckConstants.TRIGGER_AUTO,
                end.minusHours(1), end, null);
    }

    @Override
    public Long createManualTask(Long userId) {
        LocalDateTime triggerTime = LocalDateTime.now(BUSINESS_ZONE);
        // 窗口起点取上一个整点，与自动任务的小时口径保持一致
        LocalDateTime currentHourStart = triggerTime.truncatedTo(ChronoUnit.HOURS);
        Long taskId = saveTask(KnowledgeQuestionClusterCheckConstants.TRIGGER_MANUAL,
                currentHourStart.minusHours(1), triggerTime, userId);
        submitTask(taskId, userId);
        return taskId;
    }

    /** 保存统计全为零的批次摘要，返回主键。 */
    private Long saveTask(int triggerType, LocalDateTime rangeStart, LocalDateTime rangeEnd, Long userId) {
        KnowledgeQuestionClusterCheckTask task = new KnowledgeQuestionClusterCheckTask();
        task.setTriggerType(triggerType);
        task.setRangeStartTime(rangeStart);
        task.setRangeEndTime(rangeEnd);
        task.setTaskStatus(KnowledgeQuestionClusterCheckConstants.TASK_PENDING);
        task.setTotalCount(0);
        task.setSuccessCount(0);
        task.setFailedCount(0);
        task.setSkippedCount(0);
        task.setCreatedClusterCount(0);
        task.setMatchedClusterCount(0);
        task.setCreateUserId(userId);
        task.setCreateTime(LocalDateTime.now(BUSINESS_ZONE));
        task.setIsDeleted(0);
        save(task);
        return task.getId();
    }

    /** 将手工任务提交到单线程执行器；入队被拒时把任务标记为失败。 */
    private void submitTask(Long taskId, Long userId) {
        try {
            taskExecutor.execute(() -> executeTask(taskId));
        } catch (RuntimeException exception) {
            log.warn("[问题簇检测][提交失败] taskId={}，异常类型={}，原因={}",
                    taskId, exception.getClass().getSimpleName(),
                    safeMessage(exception, "任务提交失败"));
            KnowledgeQuestionClusterCheckTask task = getById(taskId);
            task.setTaskStatus(KnowledgeQuestionClusterCheckConstants.TASK_FAILED);
            task.setFailureReason("检测任务提交失败");
            task.setFinishTime(LocalDateTime.now(BUSINESS_ZONE));
            task.setUpdateUserId(userId);
            task.setUpdateTime(LocalDateTime.now(BUSINESS_ZONE));
            updateById(task);
            throw new ServiceException("检测任务提交失败，请稍后重试");
        }
    }

    @Override
    public void executeTask(Long taskId) {
        KnowledgeQuestionClusterCheckTask task = getById(taskId);
        // 状态不是待执行就放弃，防止任务被重复执行
        if (task == null
                || !Integer.valueOf(KnowledgeQuestionClusterCheckConstants.TASK_PENDING).equals(task.getTaskStatus())) {
            log.warn("[问题簇检测][任务忽略] taskId={}，任务不存在或状态不是待执行", taskId);
            return;
        }

        LocalDateTime startTime = LocalDateTime.now(BUSINESS_ZONE);
        task.setTaskStatus(KnowledgeQuestionClusterCheckConstants.TASK_RUNNING);
        task.setStartTime(startTime);
        task.setUpdateTime(startTime);
        updateById(task);

        log.info("==================== [问题簇检测][批次开始] taskId={}，触发类型={}，截止时间={} ====================",
                taskId, triggerName(task.getTriggerType()), task.getRangeEndTime());
        try {
            TaskStatistics statistics = new TaskStatistics();
            processPendingQuestions(task, statistics);
            finishTask(task, statistics, null);
        } catch (RuntimeException exception) {
            finishTask(task, new TaskStatistics(), safeMessage(exception, "检测任务执行失败"));
            log.error("==================== [问题簇检测][批次异常] taskId={}，异常类型={}，原因={} ====================",
                    taskId, exception.getClass().getSimpleName(), safeMessage(exception, "检测任务执行失败"));
        }
    }

    /**
     * 分批扫描待检测问题，直到窗口内没有新记录。
     *
     * <p>失败记录不会回写状态，因此用内存集合记录已处理 ID，
     * 避免同一批次反复取到同一条而陷入死循环。</p>
     */
    private void processPendingQuestions(KnowledgeQuestionClusterCheckTask task, TaskStatistics statistics) {
        Long operatorId = task.getCreateUserId() == null
                ? SYSTEM_OPERATOR_USER_ID : task.getCreateUserId();
        Set<Long> handledIds = new HashSet<>();

        while (true) {
            List<KnowledgeQueryLog> pending = knowledgeQueryLogService.listPending(
                    task.getRangeStartTime(), task.getRangeEndTime(), pendingCount);
            boolean processedAny = false;
            for (KnowledgeQueryLog queryLog : pending) {
                if (!handledIds.add(queryLog.getId())) {
                    continue;
                }
                processedAny = true;
                statistics.total++;
                processOne(queryLog, statistics, operatorId);
            }
            if (!processedAny) {
                break;
            }
        }
    }

    /**
     * 处理单条查询日志：召回候选 → 判定是否同一问题 → 关联或新建。
     * 单条异常只计入 failed，不中断整批。
     */
    private void processOne(KnowledgeQueryLog queryLog, TaskStatistics statistics, Long operatorId) {
        String question = normalizeQuestion(queryLog.getRewirttenQuery());
        if (question.isEmpty()) {
            skip(queryLog, statistics, "改写问题为空");
            return;
        }

        try {
            float[] vector = knowledgeQwenEmbeddingClient.embed(question);
            QuestionClusterVectorHit hit = knowledgeQuestionClusterVectorService.findMostSimilar(
                    vector, queryLog.getItemNames(), candidateTopK);
            KnowledgeQuestionCluster candidate = hit == null || hit.getQuestionClusterId() == null
                    ? null : knowledgeQuestionClusterService.getById(hit.getQuestionClusterId());

            boolean matched = false;
            if (candidate != null) {
                if (hit.getScore() >= highScore) {
                    // 高分段：向量已经很确定，省掉一次大模型调用
                    matched = true;
                } else if (hit.getScore() >= mediumScore) {
                    matched = knowledgeQuestionSemanticClient.isSameQuestion(
                            question, candidate.getStandardQuestion());
                }
            }

            if (matched) {
                associateToCluster(queryLog, candidate, question, statistics, hit.getScore());
            } else {
                createCluster(queryLog, question, statistics, operatorId);
            }
        } catch (RuntimeException exception) {
            statistics.failed++;
            log.warn("[问题簇检测][单条失败] logId={}，问题={}，异常类型={}，原因={}",
                    queryLog.getId(), question, exception.getClass().getSimpleName(),
                    exception.getMessage());
        }
    }

    /** 关联到候选簇，并把日志标记为完成。 */
    private void associateToCluster(KnowledgeQueryLog queryLog, KnowledgeQuestionCluster candidate,
                                    String question, TaskStatistics statistics, double score) {
        KnowledgeRecentQuestion recentQuestion = new KnowledgeRecentQuestion();
        recentQuestion.setQuestionId(String.valueOf(queryLog.getId()));
        recentQuestion.setRewrittenQuestion(question);
        recentQuestion.setQuestionTime(queryLog.getRequestStartTime());

        knowledgeQuestionClusterService.associateQuestion(candidate.getId(), recentQuestion);
        if (!knowledgeQueryLogService.markChecked(queryLog.getId(), candidate.getId())) {
            log.debug("[问题簇检测][重复处理] logId={} 已被其他批次完成，忽略本次关联", queryLog.getId());
            return;
        }
        statistics.matched++;
        log.info("[问题簇检测][关联成功] logId={}，clusterId={}，相似度={}，问题={}",
                queryLog.getId(), candidate.getId(), String.format("%.3f", score), question);
    }

    /** 新建沉淀中的问题簇，并同步向量。 */
    private void createCluster(KnowledgeQueryLog queryLog, String question,
                               TaskStatistics statistics, Long operatorId) {
        KnowledgeUnit unit = resolveUnit(queryLog.getItemNames());
        if (unit == null) {
            // 知识单元没建档就建不了簇：簇必须挂到单元和知识组上
            skip(queryLog, statistics, "未匹配到已建档的知识单元");
            return;
        }

        KnowledgeQuestionCluster cluster = new KnowledgeQuestionCluster();
        cluster.setStandardQuestion(question);
        cluster.setKnowledgeUnitId(unit.getId());
        cluster.setKnowledgeGroupId(unit.getKnowledgeGroupId());

        CreateQuestionClusterResult created = knowledgeQuestionClusterService.createClusterForCheck(cluster, operatorId);
        // 向量同步失败不影响建簇：MySQL 是事实来源，后续编辑会重试同步
        if (!Boolean.TRUE.equals(created.getVectorSynced())) {
            log.warn("[问题簇检测][向量待补] clusterId={}，问题={}", created.getId(), question);
        }

        if (!knowledgeQueryLogService.markChecked(queryLog.getId(), created.getId())) {
            log.debug("[问题簇检测][重复处理] logId={} 已被其他批次完成，忽略本次建簇", queryLog.getId());
            return;
        }
        statistics.created++;
        log.info("[问题簇检测][新建成功] logId={}，clusterId={}，knowledgeUnitId={}，问题={}",
                queryLog.getId(), created.getId(), unit.getId(), question);
    }

    /** 标记日志为跳过，后续批次不再扫描。 */
    private void skip(KnowledgeQueryLog queryLog, TaskStatistics statistics, String reason) {
        if (!knowledgeQueryLogService.markSkipped(queryLog.getId())) {
            return;
        }
        statistics.skipped++;
        log.info("[问题簇检测][跳过] logId={}，原因={}", queryLog.getId(), reason);
    }

    /**
     * 按名称反查知识单元。
     * 名称允许重复，按主键正序取第一条，保证同一批次结果稳定。
     */
    private KnowledgeUnit resolveUnit(List<String> itemNames) {
        if (itemNames == null || itemNames.isEmpty()) {
            return null;
        }
        for (String itemName : itemNames) {
            if (itemName == null || itemName.isBlank()) {
                continue;
            }
            KnowledgeUnit unit = knowledgeUnitService.lambdaQuery()
                    .eq(KnowledgeUnit::getKnowledgeUnitName, itemName.trim())
                    .orderByAsc(KnowledgeUnit::getId)
                    .last("LIMIT 1")
                    .one();
            if (unit != null) {
                return unit;
            }
        }
        return null;
    }

    /** 去掉首尾空白并截断到字段长度上限。 */
    private String normalizeQuestion(String text) {
        String question = text == null ? "" : text.trim();
        return question.length() > QuestionClusterConstants.MAX_QUESTION_LENGTH
                ? question.substring(0, QuestionClusterConstants.MAX_QUESTION_LENGTH)
                : question;
    }

    /** 把触发类型转成日志文案。 */
    private String triggerName(Integer triggerType) {
        return Integer.valueOf(KnowledgeQuestionClusterCheckConstants.TRIGGER_MANUAL).equals(triggerType)
                ? "管理员手工触发" : "Quartz自动触发";
    }

    /** 当前批次的内存统计，不承担单题持久化职责。 */
    private static class TaskStatistics {
        private int total;
        private int failed;
        private int skipped;
        private int created;
        private int matched;
    }

    /** 写回批次摘要；taskFailure 为 null 表示整批成功。 */
    private void finishTask(KnowledgeQuestionClusterCheckTask task,
                            TaskStatistics statistics, String taskFailure) {
        LocalDateTime finishTime = LocalDateTime.now(BUSINESS_ZONE);
        task.setTotalCount(statistics.total);
        task.setSuccessCount(statistics.created + statistics.matched);
        task.setFailedCount(statistics.failed);
        task.setSkippedCount(statistics.skipped);
        task.setCreatedClusterCount(statistics.created);
        task.setMatchedClusterCount(statistics.matched);
        task.setFinishTime(finishTime);
        task.setDurationMs(task.getStartTime() == null
                ? 0L : Duration.between(task.getStartTime(), finishTime).toMillis());
        task.setFailureReason(taskFailure);
        task.setTaskStatus(taskFailure == null
                ? KnowledgeQuestionClusterCheckConstants.TASK_COMPLETED
                : KnowledgeQuestionClusterCheckConstants.TASK_FAILED);
        task.setUpdateTime(finishTime);
        updateById(task);

        log.info("==================== [问题簇检测][批次完成] taskId={}，总数={}，关联={}，新建={}，跳过={}，本轮失败={}，耗时={}ms ====================",
                task.getId(), statistics.total, statistics.matched, statistics.created,
                statistics.skipped, statistics.failed, task.getDurationMs());
    }

    /** 提取适合业务日志展示的简短异常原因。 */
    private String safeMessage(Throwable throwable, String fallback) {
        Throwable cause = throwable.getCause() == null ? throwable : throwable.getCause();
        if (cause instanceof ServiceException && cause.getMessage() != null && !cause.getMessage().isBlank()) {
            return cause.getMessage();
        }
        return fallback;
    }
}
