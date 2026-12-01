package com.atguigu.kmp.service.impl;

import com.atguigu.kmp.client.FaqSearchClient;
import com.atguigu.kmp.constant.QuestionClusterConstants;
import com.atguigu.kmp.dto.CreateQuestionClusterResult;
import com.atguigu.kmp.dto.KnowledgeFaqModels;
import com.atguigu.kmp.dto.KnowledgeRecentQuestion;
import com.atguigu.kmp.entity.KnowledgeGroup;
import com.atguigu.kmp.entity.KnowledgeQuestionCluster;
import com.atguigu.kmp.entity.KnowledgeUnit;
import com.atguigu.kmp.mapper.KnowledgeQuestionClusterMapper;
import com.atguigu.kmp.service.KnowledgeGroupService;
import com.atguigu.kmp.service.KnowledgeQuestionClusterService;
import com.atguigu.kmp.service.KnowledgeQuestionClusterVectorService;
import com.atguigu.kmp.service.KnowledgeUnitService;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.StringUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
public class KnowledgeQuestionClusterServiceImpl extends ServiceImpl<KnowledgeQuestionClusterMapper, KnowledgeQuestionCluster> implements KnowledgeQuestionClusterService {

    /** FAQ 点击幂等键前缀，完整 key = 前缀 + requestId。 */
    private static final String FAQ_CLICK_DEDUPE_KEY_PREFIX = "kmp:faq:click:";

    /** 点击去重窗口：覆盖前端请求重试的时间范围即可。 */
    private static final Duration FAQ_CLICK_DEDUPE_TTL = Duration.ofSeconds(30);

    @Autowired
    private KnowledgeUnitService knowledgeUnitService;

    @Autowired
    private KnowledgeGroupService knowledgeGroupService;

    @Autowired
    private KnowledgeQuestionClusterVectorService knowledgeQuestionClusterVectorService;

    @Autowired
    FaqSearchClient faqSearchClient;

    @Autowired
    private RedisTemplate<Object, Object> redisTemplate;


    //知识簇分页
    @Override
    public IPage<KnowledgeQuestionCluster> selectQuestionCluster(Page<KnowledgeQuestionCluster> page, KnowledgeQuestionCluster query) {
        return baseMapper.selectQuestionCluster(page, query);
    }

    //获取问题簇详情
    @Override
    public KnowledgeQuestionCluster getQuestionClusterDetail(Long id) {
        //得到一个问题簇的详情
        KnowledgeQuestionCluster cluster = this.getById(id);
        if (cluster == null) {
            throw new ServiceException("问题簇不存在");
        }
        // 知识单元、知识组只是展示字段：被逻辑删除时降级为 null，不能让整个详情失败
        KnowledgeUnit knowledgeUnit = knowledgeUnitService.getById(cluster.getKnowledgeUnitId());
        KnowledgeGroup knowledgeGroup = knowledgeGroupService.getById(cluster.getKnowledgeGroupId());
        cluster.setKnowledgeUnitName(knowledgeUnit == null ? null : knowledgeUnit.getKnowledgeUnitName());
        cluster.setKnowledgeGroupName(knowledgeGroup == null ? null : knowledgeGroup.getKnowledgeGroupName());
        if (cluster.getRecentQuestions() == null) {
            cluster.setRecentQuestions(Collections.emptyList());
        }
        return cluster;
    }

    //添加问题簇
    @Override
    public CreateQuestionClusterResult addQuestionCluster(KnowledgeQuestionCluster cluster) {
        return saveNewCluster(cluster, SecurityUtils.getUserId());
    }

    @Override
    public CreateQuestionClusterResult createClusterForCheck(KnowledgeQuestionCluster cluster, Long userId) {
        return saveNewCluster(cluster, userId);
    }

    /**
     * 初始化统计字段并保存，再尽力同步向量。
     * 页面新增与检测任务建簇共用，区别只在操作人来源：页面取登录上下文，定时任务传系统用户。
     */
    private CreateQuestionClusterResult saveNewCluster(KnowledgeQuestionCluster cluster, Long userId) {
        //初始化6个统计字段
        cluster.setAssociationCount(0L);
        cluster.setFaqClickCount(0L);
        cluster.setExposureCount(0L);
        cluster.setHelpfulCount(0L);
        cluster.setUnhelpfulCount(0L);
        cluster.setRefusalCount(0L);
        //服务端补全字段
        cluster.setId(null);
        cluster.setStatus(0);
        cluster.setRecentQuestions(Collections.emptyList());
        cluster.setCreateUserId(userId);
        cluster.setCreateTime(LocalDateTime.now());
        cluster.setUpdateTime(LocalDateTime.now());
        cluster.setIsDeleted(0);
        //保存问题簇
        save(cluster);
        //落库成功后再同步向量：向量是派生数据，失败不回滚，只把结果告诉前端
        boolean vectorSynced = true;
        try {
            knowledgeQuestionClusterVectorService.saveQuestionClusterVector(cluster);
        } catch (RuntimeException e) {
            vectorSynced = false;
            log.warn("问题簇向量同步失败，clusterId={}", cluster.getId(), e);
        }
        CreateQuestionClusterResult result = new CreateQuestionClusterResult();
        result.setId(cluster.getId());
        result.setVectorSynced(vectorSynced);
        return result;
    }

    /**
     * 追加关联：把本次问题快照插到最近关联问题头部，并累计关联次数。
     * 走 updateById 而不是 lambdaUpdate，确保 recentQuestions 的 TypeHandler 生效。
     */
    @Override
    public void associateQuestion(Long clusterId, KnowledgeRecentQuestion recentQuestion) {
        if (clusterId == null || recentQuestion == null) {
            throw new ServiceException("关联问题参数不完整");
        }
        KnowledgeQuestionCluster current = this.getById(clusterId);
        if (current == null) {
            throw new ServiceException("问题簇不存在或已删除");
        }

        List<KnowledgeRecentQuestion> recentQuestions = current.getRecentQuestions() == null
                ? new ArrayList<>() : new ArrayList<>(current.getRecentQuestions());
        recentQuestions.add(0, recentQuestion);
        if (recentQuestions.size() > QuestionClusterConstants.RECENT_QUESTION_LIMIT) {
            recentQuestions = new ArrayList<>(
                    recentQuestions.subList(0, QuestionClusterConstants.RECENT_QUESTION_LIMIT));
        }

        current.setRecentQuestions(recentQuestions);
        current.setAssociationCount(
                (current.getAssociationCount() == null ? 0L : current.getAssociationCount()) + 1);
        current.setUpdateTime(LocalDateTime.now());
        updateById(current);
    }

    //更新问题簇
    @Override
    public void updateQuestionCluster(KnowledgeQuestionCluster cluster) {
        if (cluster == null || cluster.getId() == null) {
            throw new ServiceException("问题簇ID不能为空");
        }
        KnowledgeQuestionCluster current = this.getById(cluster.getId());
        if (current == null) {
            throw new ServiceException("问题簇不存在或已删除");
        }

        // 只更新前端允许修改的四个业务字段，状态和统计字段由服务端维护
        boolean updated = this.lambdaUpdate()
                .eq(KnowledgeQuestionCluster::getId, cluster.getId())
                // 乐观并发：编辑期间状态被别人改过就直接失败，避免覆盖发布/取消发布的结果
                .eq(KnowledgeQuestionCluster::getStatus, current.getStatus())
                .set(KnowledgeQuestionCluster::getStandardQuestion, cluster.getStandardQuestion())
                .set(KnowledgeQuestionCluster::getStandardAnswer, cluster.getStandardAnswer())
                .set(KnowledgeQuestionCluster::getKnowledgeUnitId, cluster.getKnowledgeUnitId())
                .set(KnowledgeQuestionCluster::getKnowledgeGroupId, cluster.getKnowledgeGroupId())
                .set(KnowledgeQuestionCluster::getUpdateUserId, SecurityUtils.getUserId())
                .set(KnowledgeQuestionCluster::getUpdateTime, LocalDateTime.now())
                .update();
        if (!updated) {
            throw new ServiceException("问题簇状态已变化，请刷新后重试");
        }

        // 库更新成功后重新读一次，后续的向量与索引同步都以最新数据为准
        KnowledgeQuestionCluster latest = this.getById(cluster.getId());

        // 同步向量：标准问题变了，向量必须重算。
        // 失败只记日志，数据以 MySQL 为准，可以走后续的向量重试接口补。
        try {
            knowledgeQuestionClusterVectorService.saveQuestionClusterVector(latest);
        } catch (RuntimeException e) {
            log.warn("问题簇已更新但向量同步失败，clusterId={}", cluster.getId(), e);
        }

        // 已发布的问题簇内容变了，FAQ 联想索引要同步刷新；
        // 失败只告警：库是事实来源，联想时还会回 MySQL 复核状态，不会把下架条目放出去
        if (Integer.valueOf(QuestionClusterConstants.STATUS_PUBLISHED).equals(latest.getStatus())) {
            try {
                faqSearchClient.saveFaq(latest);
            } catch (RuntimeException e) {
                log.warn("问题簇已更新但 FAQ 索引同步失败，clusterId={}", cluster.getId(), e);
            }
        }
    }

    //删除问题簇
    @Override
    public void removeQuestionCluster(Long id) {
        if (id == null) {
            throw new ServiceException("问题簇ID不能为空");
        }
        KnowledgeQuestionCluster current = this.getById(id);
        if (current == null) {
            throw new ServiceException("问题簇不存在或已删除");
        }
        // 已发布的 FAQ 不允许直接删：前端只是隐藏了按钮，接口必须自己拦
        if (Integer.valueOf(QuestionClusterConstants.STATUS_PUBLISHED).equals(current.getStatus())) {
            throw new ServiceException("已发布的问题簇不能删除，请先取消发布");
        }

        // 先清向量再删库：向量删除失败时本地记录保留，不会留下查不到的孤儿数据
        knowledgeQuestionClusterVectorService.deleteQuestionClusterVector(id);
        this.removeById(id);   // @TableLogic：实际执行 UPDATE ... SET is_deleted = 1
        log.info("问题簇已删除，clusterId={}", id);
    }


    //问题簇发布为faq
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void publishQuestionCluster(Long id) {
        if (id == null) {
            throw new ServiceException("问题簇ID不能为空");
        }
        KnowledgeQuestionCluster current = this.getById(id);
        if (current == null) {
            throw new ServiceException("问题簇不存在或已删除");
        }
        // 幂等：已经发布过就直接成功返回，用户连点两次按钮不该看到报错
        if (Integer.valueOf(QuestionClusterConstants.STATUS_PUBLISHED).equals(current.getStatus())) {
            log.debug("问题簇已是已发布状态，无需重复发布，clusterId={}", id);
            return;
        }

        // 先抢占状态：并发发布时只有一个请求能改成已发布，落败的直接失败
        boolean published = updateStatus(id, current.getStatus(), QuestionClusterConstants.STATUS_PUBLISHED);
        if (!published) {
            throw new ServiceException("问题簇状态已变化，请刷新后重试");
        }

        // 再写 ES：失败时抛异常让事务回滚，库和索引保持一致
        try {
            faqSearchClient.saveFaq(current);
        } catch (RuntimeException e) {
            log.error("FAQ 索引写入失败，clusterId={}", id, e);
            throw new ServiceException("FAQ 索引同步失败，请稍后重试");
        }
        log.info("问题簇已发布为FAQ，clusterId={}", id);
    }

    //取消发布faq
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void unpublishQuestionCluster(Long id) {
        if (id == null) {
            throw new ServiceException("问题簇ID不能为空");
        }
        KnowledgeQuestionCluster current = this.getById(id);
        if (current == null) {
            throw new ServiceException("问题簇不存在或已删除");
        }
        // 幂等：本来就不是已发布状态，直接成功返回
        if (!Integer.valueOf(QuestionClusterConstants.STATUS_PUBLISHED).equals(current.getStatus())) {
            log.debug("问题簇当前不是已发布状态，无需取消发布，clusterId={}", id);
            return;
        }

        // 先改库：已发布 -> 待发布，带旧状态条件防止并发覆盖
        boolean unpublished = updateStatus(id, QuestionClusterConstants.STATUS_PUBLISHED,
                QuestionClusterConstants.STATUS_PENDING);
        if (!unpublished) {
            throw new ServiceException("问题簇状态已变化，请刷新后重试");
        }

        // 再删 ES：失败时抛异常让事务回滚，状态仍是已发布，用户可以重试
        try {
            faqSearchClient.deleteFaq(id);
        } catch (RuntimeException e) {
            log.error("FAQ 索引删除失败，clusterId={}", id, e);
            throw new ServiceException("FAQ 索引删除失败，请稍后重试");
        }
        log.info("问题簇已取消发布，clusterId={}", id);
    }

    /**
     * 获取热门FAQ：当前知识单元下已发布的问题簇，按热度分取前 N 条。
     * 成功返回一次就累计一次曝光，用于下一次排序。
     *
     * @param itemName 外部知识库识别的知识单元名称
     * @return 不含答案的 FAQ 列表
     */
    @Override
    public List<KnowledgeFaqModels.KnowledgeFaqItem> listRecommendedFaqs(String itemName) {
        String normalizedItemName = itemName == null ? "" : itemName.trim();
        if (normalizedItemName.isEmpty()) {
            return Collections.emptyList();
        }

        List<KnowledgeQuestionCluster> clusters = baseMapper.selectRecommendedFaqs(
                normalizedItemName, QuestionClusterConstants.FAQ_RECOMMENDATION_LIMIT);
        if (clusters.isEmpty()) {
            // 没有推荐结果时不要执行空 IN 更新
            return Collections.emptyList();
        }

        // 曝光计数交给数据库自增：Java 里读出来 +1 再写回，并发时会互相覆盖
        List<Long> clusterIds = clusters.stream()
                .map(KnowledgeQuestionCluster::getId)
                .toList();
        this.lambdaUpdate()
                .in(KnowledgeQuestionCluster::getId, clusterIds)
                // 从查询到更新之间可能有人取消发布，再复核一次状态
                .eq(KnowledgeQuestionCluster::getStatus, QuestionClusterConstants.STATUS_PUBLISHED)
                .setSql("exposure_count = COALESCE(exposure_count, 0) + 1")
                .update();

        return clusters.stream()
                .map(this::toFaqItem)
                .toList();
    }

    /** 转成不含答案的展示对象。 */
    private KnowledgeFaqModels.KnowledgeFaqItem toFaqItem(KnowledgeQuestionCluster cluster) {
        KnowledgeFaqModels.KnowledgeFaqItem item = new KnowledgeFaqModels.KnowledgeFaqItem();
        item.setId(cluster.getId());
        item.setStandardQuestion(cluster.getStandardQuestion());
        return item;
    }

    /**
     * FAQ 输入联想，两段式：
     * ES 找候选（分词、相关度），MySQL 验资格（发布状态）。
     */
    @Override
    public List<KnowledgeFaqModels.KnowledgeFaqItem> listSuggestedFaqs(String keyword) {
        String normalizedKeyword = keyword == null ? "" : keyword.trim();
        // 输入太短没有联想价值，也避免无意义的 ES 请求
        if (normalizedKeyword.length() < QuestionClusterConstants.FAQ_SUGGESTION_MIN_LENGTH) {
            return Collections.emptyList();
        }

        List<Long> candidateIds = faqSearchClient.searchFaqIds(
                normalizedKeyword,
                QuestionClusterConstants.FAQ_SUGGESTION_LIMIT,
                QuestionClusterConstants.FAQ_SUGGESTION_MIN_SCORE);
        if (candidateIds.isEmpty()) {
            return Collections.emptyList();
        }

        // MySQL 复核发布状态：已下架的条目即使 ES 索引没删干净，也不能返回给用户
        List<KnowledgeQuestionCluster> publishedClusters = this.lambdaQuery()
                .select(KnowledgeQuestionCluster::getId, KnowledgeQuestionCluster::getStandardQuestion)
                .in(KnowledgeQuestionCluster::getId, candidateIds)
                .eq(KnowledgeQuestionCluster::getStatus, QuestionClusterConstants.STATUS_PUBLISHED)
                .list();
        if (publishedClusters.isEmpty()) {
            return Collections.emptyList();
        }

        Map<Long, KnowledgeQuestionCluster> publishedById = new HashMap<>(publishedClusters.size());
        for (KnowledgeQuestionCluster cluster : publishedClusters) {
            publishedById.put(cluster.getId(), cluster);
        }

        // IN 查询不保证返回顺序，以 ES 的候选顺序为准重排，才能保留相关度排序
        List<KnowledgeFaqModels.KnowledgeFaqItem> faqItems = new ArrayList<>(publishedClusters.size());
        for (Long candidateId : candidateIds) {
            KnowledgeQuestionCluster cluster = publishedById.get(candidateId);
            if (cluster == null) {
                // 已删除或已取消发布，跳过
                continue;
            }
            faqItems.add(toFaqItem(cluster));
        }
        return faqItems;
    }

    /**
     * 点选 FAQ 获取答案：复核发布状态后返回，并按 requestId 幂等累计点击。
     */
    @Override
    public KnowledgeFaqModels.KnowledgeFaqAnswer getFaqAnswer(Long id, String requestId) {
        if (id == null) {
            throw new ServiceException("FAQ ID 不能为空");
        }
        KnowledgeQuestionCluster cluster = this.getById(id);
        // 不存在和已下架返回同一句话，不泄露"存在但已下架"这个信息
        if (cluster == null
                || !Integer.valueOf(QuestionClusterConstants.STATUS_PUBLISHED).equals(cluster.getStatus())) {
            throw new ServiceException("FAQ 不存在或已下架");
        }
        if (StringUtils.isBlank(cluster.getStandardAnswer())) {
            throw new ServiceException("该 FAQ 暂无答案");
        }

        // 幂等：同一 requestId 在窗口期内只累计一次点击，页面重试不会重复计数
        increaseFaqClickCount(id, requestId);

        KnowledgeFaqModels.KnowledgeFaqAnswer answer = new KnowledgeFaqModels.KnowledgeFaqAnswer();
        answer.setId(cluster.getId());
        answer.setStandardQuestion(cluster.getStandardQuestion());
        answer.setStandardAnswer(cluster.getStandardAnswer());
        return answer;
    }

    /**
     * 按 requestId 去重后累加点击次数。
     * 用 Redis SETNX 抢占：抢到的那一次才计数，重试的请求直接跳过。
     * 计数失败不影响用户拿答案，所以只记日志不抛异常。
     */
    private void increaseFaqClickCount(Long id, String requestId) {
        if (StringUtils.isBlank(requestId)) {
            return;
        }
        try {
            Boolean firstClick = redisTemplate.opsForValue()
                    .setIfAbsent(FAQ_CLICK_DEDUPE_KEY_PREFIX + requestId, "1", FAQ_CLICK_DEDUPE_TTL);
            if (!Boolean.TRUE.equals(firstClick)) {
                return;
            }
            this.lambdaUpdate()
                    .eq(KnowledgeQuestionCluster::getId, id)
                    .eq(KnowledgeQuestionCluster::getStatus, QuestionClusterConstants.STATUS_PUBLISHED)
                    .setSql("faq_click_count = COALESCE(faq_click_count, 0) + 1")
                    .update();
        } catch (RuntimeException e) {
            log.warn("FAQ 点击计数失败，faqId={}", id, e);
        }
    }
    /**
     * 状态流转：带旧状态条件，返回 false 说明状态已被别人改过。
     */
    private boolean updateStatus(Long id, int oldStatus, int newStatus) {
        return this.lambdaUpdate()
                .eq(KnowledgeQuestionCluster::getId, id)
                .eq(KnowledgeQuestionCluster::getStatus, oldStatus)
                .set(KnowledgeQuestionCluster::getStatus, newStatus)
                .set(KnowledgeQuestionCluster::getUpdateUserId, SecurityUtils.getUserId())
                .set(KnowledgeQuestionCluster::getUpdateTime, LocalDateTime.now())
                .update();
    }

}


