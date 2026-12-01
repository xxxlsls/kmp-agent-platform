package com.atguigu.kmp.service;

import com.atguigu.kmp.entity.KnowledgeQuerySession;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.IService;

/**
 * 知识查询会话业务接口。
 */
public interface KnowledgeQuerySessionService extends IService<KnowledgeQuerySession> {

    /**
     * 分页查询当前用户的知识查询会话。
     *
     * @param page  分页参数
     * @param query 查询条件，仅 sessionTitle 参与模糊过滤，可为 null
     * @return 会话分页数据
     */
    IPage<KnowledgeQuerySession> getPageList(Page<KnowledgeQuerySession> page, KnowledgeQuerySession query);

    KnowledgeQuerySession createSessionIndex(String sessionTitle);

    void removeSessionIndex(Long id);

    /**
     * 逻辑删除当前用户的全部未删除会话。
     *
     * @return 是否清理到了会话（true 表示至少删除了一条）
     */
    boolean removeAllSessions();
}
