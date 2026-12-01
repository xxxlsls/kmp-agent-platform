package com.atguigu.kmp.service;

import com.atguigu.kmp.entity.KnowledgeQueryLog;
import com.baomidou.mybatisplus.spring.service.IService;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 知识查询日志服务，供问题簇检测读取待处理问题并回写检测状态。
 */
public interface KnowledgeQueryLogService extends IService<KnowledgeQueryLog> {

    /**
     * 查询检测窗口内尚未处理的正常回答日志。
     *
     * <p>只取 query_status = 1、answer_type = 0 且有改写问题的记录：
     * 拒答与澄清追问不代表真实知识诉求，不能拿来建簇。</p>
     *
     * @param rangeStart 窗口开始时间，包含
     * @param rangeEnd   窗口结束时间，不包含
     * @param limit      单次最多取多少条
     * @return 按提问时间正序排列的待检测日志
     */
    List<KnowledgeQueryLog> listPending(LocalDateTime rangeStart, LocalDateTime rangeEnd, int limit);

    /**
     * 标记日志已完成检测并记录关联或创建的问题簇。
     *
     * @param logId            查询日志 ID
     * @param questionClusterId 问题簇 ID
     * @return 是否更新成功；已是完成状态时返回 false，用于幂等控制
     */
    boolean markChecked(Long logId, Long questionClusterId);

    /**
     * 标记日志为已跳过，后续批次不再扫描。
     *
     * @param logId 查询日志 ID
     * @return 是否更新成功
     */
    boolean markSkipped(Long logId);
}
