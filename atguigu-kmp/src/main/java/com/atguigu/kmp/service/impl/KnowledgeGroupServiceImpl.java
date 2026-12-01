package com.atguigu.kmp.service.impl;

import com.atguigu.kmp.entity.KnowledgeGroup;
import com.atguigu.kmp.mapper.KnowledgeGroupMapper;
import com.atguigu.kmp.service.KnowledgeGroupService;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.system.service.ISysUserService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 知识组业务实现。
 */
@Slf4j

@Service
public class KnowledgeGroupServiceImpl extends ServiceImpl<KnowledgeGroupMapper, KnowledgeGroup>
        implements KnowledgeGroupService {

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean addKnowledgeGroup(KnowledgeGroup knowledgeGroup) {
        // 新增时主键、审计字段与逻辑删除标记一律由后端赋值，忽略前端传入值
        knowledgeGroup.setId(null);
        knowledgeGroup.setKnowledgeGroupName(this.normalizeAndValidateName(knowledgeGroup.getKnowledgeGroupName()));
        this.assertNameUnique(knowledgeGroup.getKnowledgeGroupName(), null);
        this.applyDefaultFlag(knowledgeGroup, null);

        Long userId = SecurityUtils.getUserId();
        LocalDateTime now = LocalDateTime.now();
        knowledgeGroup.setCreateUserId(userId);
        knowledgeGroup.setCreateTime(now);
        knowledgeGroup.setUpdateUserId(null);
        knowledgeGroup.setUpdateTime(null);
        knowledgeGroup.setIsDeleted(0);

        log.info("新增知识组，name={}，createUserId={}", knowledgeGroup.getKnowledgeGroupName(),userId);
        return this.save(knowledgeGroup);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean updateKnowledgeGroup(KnowledgeGroup knowledgeGroup) {
        // 修改时只接收 id、名称、说明、默认标志，其余字段一律由后端维护
        if (knowledgeGroup.getId() == null) {
            throw new ServiceException("知识组 ID 不能为空");
        }
        KnowledgeGroup existing = this.getExistingGroup(knowledgeGroup.getId());
        knowledgeGroup.setKnowledgeGroupName(this.normalizeAndValidateName(knowledgeGroup.getKnowledgeGroupName()));
        this.assertNameUnique(knowledgeGroup.getKnowledgeGroupName(), knowledgeGroup.getId());
        this.applyDefaultFlag(knowledgeGroup, knowledgeGroup.getId());

        existing.setKnowledgeGroupName(knowledgeGroup.getKnowledgeGroupName());
        existing.setKnowledgeGroupDesc(knowledgeGroup.getKnowledgeGroupDesc());
        existing.setIsDefault(knowledgeGroup.getIsDefault());
        existing.setUpdateUserId(SecurityUtils.getUserId());
        existing.setUpdateTime(LocalDateTime.now());

        log.info("修改知识组，id={}，name={}，updateUserId={}",
                existing.getId(), existing.getKnowledgeGroupName(), existing.getUpdateUserId());
        return this.updateById(existing);
    }

    @Override
    public IPage<KnowledgeGroup> pageKnowledgeGroups(Page<KnowledgeGroup> page, KnowledgeGroup knowledgeGroup) {
        return this.page(page, new QueryWrapper<>(knowledgeGroup));
    }

    @Override
    public KnowledgeGroup getKnowledgeGroupDetail(Long id) {

        log.info("获取知识组详情，id={}", id);
        KnowledgeGroup knowledgeGroup = this.getExistingGroup(id);
        knowledgeGroup.setCreateUserName(this.findUserDisplayName(knowledgeGroup.getCreateUserId()));
        knowledgeGroup.setUpdateUserName(this.findUserDisplayName(knowledgeGroup.getUpdateUserId()));
        return knowledgeGroup;
    }

    /**
     * 查询未删除知识组的下拉选项，只查询展示所需的 ID、名称和默认标志。
     * @TableLogic 会自动追加 is_deleted = 0 条件。
     */
    @Override
    public List<KnowledgeGroup> listKnowledgeGroupOptions() {
        return this.lambdaQuery()
                .select(KnowledgeGroup::getId,
                        KnowledgeGroup::getKnowledgeGroupName,
                        KnowledgeGroup::getIsDefault)
                .orderByAsc(KnowledgeGroup::getId)
                .list();
    }

    /**
     * 删除知识组
     * @param id 知识组ID
     * @return 删除结果
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int myremoveById(Long id) {
        if (id == null) {
            throw new ServiceException("知识组 ID 不能为空");
        }
        // getById 自带 is_deleted = 0 条件，逻辑删除的数据同样视为不存在
        KnowledgeGroup existing = this.getExistingGroup(id);

        log.info("删除知识组，id={}，name={}", id, existing.getKnowledgeGroupName());
        // 实体上有 @TableLogic，removeById 执行的是 UPDATE ... SET is_deleted = 1
        return this.removeById(id) ? 1 : 0;
    }
    /**
     * 校验并规范化知识组名称，返回去除首尾空白后的名称。
     */
    private String normalizeAndValidateName(String name) {
        if (!StringUtils.hasText(name)) {
            throw new ServiceException("知识组名称不能为空");
        }
        return name.trim();
    }

    /**
     * 校验名称未被其他未删除的知识组占用（@TableLogic 会自动追加 is_deleted = 0 条件）。
     *
     * @param excludeId 需要排除的知识组 ID：修改时传自身 ID，新增时传 null
     */
    private void assertNameUnique(String name, Long excludeId) {
        boolean nameExists = this.lambdaQuery()
                .eq(KnowledgeGroup::getKnowledgeGroupName, name)
                .ne(excludeId != null, KnowledgeGroup::getId, excludeId)
                .exists();
        if (nameExists) {
            throw new ServiceException("知识组名称已存在");
        }
    }

    /**
     * 同一时间只允许一个默认知识组：置为默认时取消其他知识组的默认标志，否则将标志重置为 0。
     *
     * @param excludeId 需要排除的知识组 ID：修改时传自身 ID，新增时传 null
     */
    private void applyDefaultFlag(KnowledgeGroup knowledgeGroup, Long excludeId) {
        if (Integer.valueOf(1).equals(knowledgeGroup.getIsDefault())) {
            this.lambdaUpdate()
                    .eq(KnowledgeGroup::getIsDefault, 1)
                    .ne(excludeId != null, KnowledgeGroup::getId, excludeId)
                    .set(KnowledgeGroup::getIsDefault, 0)
                    .update();
        } else {
            knowledgeGroup.setIsDefault(0);
        }
    }

    /**
     * 按 ID 查询未删除的知识组，不存在时抛出业务异常。
     */
    private KnowledgeGroup getExistingGroup(Long id) {
        KnowledgeGroup knowledgeGroup = this.getById(id);
        if (knowledgeGroup == null) {
            throw new ServiceException("知识组不存在或已删除");
        }
        return knowledgeGroup;
    }

    /**
     * 根据用户 ID 获取用于展示的昵称。
     */
    @Autowired
    private ISysUserService sysUserService;
    private String findUserDisplayName(Long userId) {
        if (userId == null) {
            return null;
        }
        SysUser user = sysUserService.selectUserById(userId);
        return user.getNickName();
    }

}
