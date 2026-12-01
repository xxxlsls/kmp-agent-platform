package com.atguigu.kmp.service;

import com.atguigu.kmp.dto.CreateQuestionClusterResult;
import com.atguigu.kmp.dto.KnowledgeFaqModels;
import com.atguigu.kmp.dto.KnowledgeRecentQuestion;
import com.atguigu.kmp.entity.KnowledgeQuestionCluster;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.IService;
import jakarta.validation.constraints.Positive;
import org.springframework.stereotype.Service;

import java.util.List;


@Service
public interface KnowledgeQuestionClusterService  extends IService<KnowledgeQuestionCluster> {


    //分页查询问题簇
    IPage<KnowledgeQuestionCluster> selectQuestionCluster(Page<KnowledgeQuestionCluster> page, KnowledgeQuestionCluster query);

    //获取问题簇详情
    KnowledgeQuestionCluster getQuestionClusterDetail(@Positive(message = "问题簇 ID 不正确") Long id);

    //添加问题簇
    CreateQuestionClusterResult addQuestionCluster(KnowledgeQuestionCluster cluster);

    /**
     * 编辑问题簇的业务字段，并尽力同步向量。
     * 只接受 standardQuestion、standardAnswer、knowledgeUnitId、knowledgeGroupId，
     * 状态与统计字段由服务端维护，不随编辑变更。
     *
     * @param cluster 含 id 的可编辑字段
     */
    void updateQuestionCluster(KnowledgeQuestionCluster cluster);

    /**
     * 逻辑删除未发布的问题簇，并清理 Milvus 中的向量。
     *
     * @param id 问题簇主键
     */
    void removeQuestionCluster(Long id);

    /**
     * 发布沉淀中或待发布的问题簇，并写入 FAQ 联想索引。
     * 已发布时重复调用属于幂等成功。
     *
     * @param id 问题簇主键
     */
    void publishQuestionCluster(@Positive(message = "问题簇ID不正确") Long id);

    /**
     * 取消发布已发布的问题簇，并从 FAQ 联想索引删除文档。
     * 未发布时重复调用属于幂等成功。
     *
     * @param id 问题簇主键
     */
    void unpublishQuestionCluster(@Positive(message = "问题簇 ID 不正确") Long id);

    List<KnowledgeFaqModels.KnowledgeFaqItem> listRecommendedFaqs(String itemName);

    /**
     * 根据输入内容查询 FAQ 联想。
     * ES 只负责召回候选，返回前会回 MySQL 复核发布状态，输出不含答案。
     *
     * @param keyword 用户当前输入内容
     * @return 按 ES 相关度排序的 FAQ 列表
     */
    List<KnowledgeFaqModels.KnowledgeFaqItem> listSuggestedFaqs(String keyword);

    /**
     * 点选 FAQ 获取标准答案，并累计一次点击。
     * 同一 requestId 在重试窗口内只计一次（页面重试必须复用同一请求 ID）。
     *
     * @param id        FAQ 主键
     * @param requestId 幂等请求 ID
     * @return 带答案的 FAQ
     */
    KnowledgeFaqModels.KnowledgeFaqAnswer getFaqAnswer(Long id, String requestId);

    /**
     * 追加一次关联：关联次数 +1，并把问题快照插入最近关联问题列表。
     *
     * <p>供问题簇检测在异步线程调用，因此不读取登录上下文。</p>
     *
     * @param clusterId       问题簇 ID
     * @param recentQuestion  本次关联的问题快照
     */
    void associateQuestion(Long clusterId, KnowledgeRecentQuestion recentQuestion);

    /**
     * 检测任务专用建簇：与页面新增走同一套初始化逻辑，但显式传入操作人。
     *
     * @param cluster 待新增的问题簇，只需标准问题、知识单元、知识组
     * @param userId  操作人 ID，定时任务传系统用户
     * @return 新建结果，含向量同步状态
     */
    CreateQuestionClusterResult createClusterForCheck(KnowledgeQuestionCluster cluster, Long userId);
}
