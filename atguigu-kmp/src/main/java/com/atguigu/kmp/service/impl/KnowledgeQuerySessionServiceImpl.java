package com.atguigu.kmp.service.impl;

import com.atguigu.kmp.entity.KnowledgeQuerySession;
import com.atguigu.kmp.mapper.KnowledgeQuerySessionMapper;
import com.atguigu.kmp.service.KnowledgeQuerySessionService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.StringUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Slf4j
public class KnowledgeQuerySessionServiceImpl
        extends ServiceImpl<KnowledgeQuerySessionMapper, KnowledgeQuerySession>
        implements KnowledgeQuerySessionService {

    @Override
    public IPage<KnowledgeQuerySession> getPageList(Page<KnowledgeQuerySession> page,
                                                    KnowledgeQuerySession query) {
        // 这里写你的实现
        Long userId = SecurityUtils.getUserId();
        String sessionTitle = query == null ? null : query.getSessionTitle();
        log.info("开始分页查询知识会话，userId={}，sessionTitle={}", userId, sessionTitle);

        LambdaQueryWrapper<KnowledgeQuerySession> wrapper = new LambdaQueryWrapper<KnowledgeQuerySession>()
                .eq(KnowledgeQuerySession::getCreateUserId, userId)
                .like(StringUtils.isNotBlank(sessionTitle), KnowledgeQuerySession::getSessionTitle, sessionTitle)
                .orderByDesc(KnowledgeQuerySession::getCreateTime);
        return this.page(page, wrapper);
    }

    @Override
    public KnowledgeQuerySession createSessionIndex(String sessionTitle) {
        KnowledgeQuerySession session = new KnowledgeQuerySession();
        session.setSessionTitle(sessionTitle);
        Long userId = SecurityUtils.getUserId();
        session.setCreateUserId(userId);
        session.setUpdateUserId(userId);
        this.save(session);          // 自增主键回填到 session.id
        // TODO 调外部知识库建索引，用 session.getId() 作为会话ID
        return session;
    }

    /**
     * 逻辑删除当前用户的会话索引。
     * 实体上有 @TableLogic，条件删除实际执行 UPDATE ... SET is_deleted = 1，
     * 记录仍留在库中，列表查询会被自动过滤。删除条件带上 create_user_id，
     * 保证只能删自己的会话，同时"不存在"和"不是自己的"返回同一个提示，不泄露 id 是否存在。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void removeSessionIndex(Long id) {
        if (id == null) {
            throw new ServiceException("会话ID不能为空");
        }
        Long userId = SecurityUtils.getUserId();
        log.info("开始删除知识查询会话索引，sessionId={}，userId={}", id, userId);

        boolean removed = this.lambdaUpdate()
                .eq(KnowledgeQuerySession::getId, id)
                .eq(KnowledgeQuerySession::getCreateUserId, userId)
                .remove();
        if (!removed) {
            throw new ServiceException("会话不存在或无权操作");
        }
        log.info("知识查询会话索引已删除，sessionId={}", id);

        // TODO 调外部知识库删除索引，外部失败需补偿处理
    }

    /**
     * 逻辑删除当前用户的全部未删除会话。
     * 条件只带 create_user_id，@TableLogic 会自动追加 is_deleted = 0 并改成 UPDATE 语句，
     * 返回值为 false 时说明该用户当前没有可清理的会话，不算失败。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean removeAllSessions() {
        Long userId = SecurityUtils.getUserId();
        log.info("开始清理当前用户全部知识查询会话，userId={}", userId);

        boolean removed = this.lambdaUpdate()
                .eq(KnowledgeQuerySession::getCreateUserId, userId)
                .remove();
        log.info("知识查询会话清理完成，userId={}，是否清理到会话={}", userId, removed);

        // TODO 调外部知识库批量删除索引，外部失败需补偿处理
        return removed;
    }

}
