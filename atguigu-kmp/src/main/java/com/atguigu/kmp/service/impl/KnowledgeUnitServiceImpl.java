package com.atguigu.kmp.service.impl;

import com.atguigu.kmp.dto.DeleteDocumentChunksResponse;
import com.atguigu.kmp.dto.KnowledgeChunk;
import com.atguigu.kmp.dto.KnowledgeChunkPageResponse;
import com.atguigu.kmp.dto.KnowledgeUnitDto;
import com.atguigu.kmp.entity.KnowledgeGroup;
import com.atguigu.kmp.entity.KnowledgeUnit;
import com.atguigu.kmp.mapper.KnowledgeUnitMapper;
import com.atguigu.kmp.service.KnowledgeGroupService;
import com.atguigu.kmp.service.KnowledgeUnitService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.ruoyi.common.constant.HttpStatus;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.SecurityUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 知识单元业务实现。
 */
@Slf4j
@Service
public class KnowledgeUnitServiceImpl extends ServiceImpl<KnowledgeUnitMapper, KnowledgeUnit>
        implements KnowledgeUnitService {

    /**
     * 分页默认值，前端未传时兜底。
     */
    private static final long DEFAULT_PAGE_NUM = 1L;
    private static final long DEFAULT_PAGE_SIZE = 10L;

    @Autowired
    private KnowledgeGroupService knowledgeGroupService;

    /**
     * 调用外部知识库的 HTTP 客户端，见 KmpConfig#knowledgeSystemRestClient。
     */
    @Autowired
    @Qualifier("knowledgeSystemRestClient")
    private RestClient restClient;

    @Value("${kmp.minio-public-endpoint}")
    private String minioEndpoint;

    /**
     * 按名称模糊、知识组精确匹配查询未删除的知识单元，并补齐知识组名称和文件下载地址。
     * 逻辑删除由实体上的 @TableLogic 自动追加 is_deleted = 0。
     */
    @Override
    public TableDataInfo getPageList(KnowledgeUnitDto knowledgeUnitDto) {
        long pageNum = knowledgeUnitDto.getPageNum() == null || knowledgeUnitDto.getPageNum() < 1
                ? DEFAULT_PAGE_NUM : knowledgeUnitDto.getPageNum();
        long pageSize = knowledgeUnitDto.getPageSize() == null || knowledgeUnitDto.getPageSize() < 1
                ? DEFAULT_PAGE_SIZE : knowledgeUnitDto.getPageSize();

        LambdaQueryWrapper<KnowledgeUnit> wrapper = new LambdaQueryWrapper<KnowledgeUnit>()
                .like(StringUtils.hasText(knowledgeUnitDto.getKnowledgeUnitName()),
//
                        KnowledgeUnit::getKnowledgeUnitName, knowledgeUnitDto.getKnowledgeUnitName())
                .eq(knowledgeUnitDto.getKnowledgeGroupId() != null,
                        KnowledgeUnit::getKnowledgeGroupId, knowledgeUnitDto.getKnowledgeGroupId())
                .orderByDesc(KnowledgeUnit::getCreateTime);

        Page<KnowledgeUnit> page = this.page(new Page<>(pageNum, pageSize), wrapper);
        List<KnowledgeUnit> records = page.getRecords();
        this.fillDisplayFields(records);

        TableDataInfo tableDataInfo = new TableDataInfo(records, page.getTotal());
        tableDataInfo.setCode(HttpStatus.SUCCESS);
        tableDataInfo.setMsg("查询成功");
        return tableDataInfo;
    }

    /**
     * 按 ID
     * 查询未删除的知识单元，补齐知识组名称与完整下载地址。
     * 逻辑删除由实体上的 @TableLogic 自动追加 is_deleted= 0。
     */
    @Override
    public KnowledgeUnit getbyKnowledgeUnitId(Long id) {
        if (id == null) {
            throw new ServiceException("知识单元ID不能为空");
        }
        KnowledgeUnit knowledgeUnit = this.getById(id);
        if (knowledgeUnit == null) {
            throw new ServiceException("知识单元不存在或者已经删除");
        }
        this.fillDisplayFields(List.of(knowledgeUnit));
        return knowledgeUnit;
    }

    /**
     * 只更新名称和所属知识组，其余字段（文档、切片数、创建人等）不接受前端修改。
     */
    @Override
    public boolean updateKnowledgeUnit(KnowledgeUnit knowledgeUnit) {
        KnowledgeUnit existing = this.getById(knowledgeUnit.getId());
        if (existing == null) {
            throw new ServiceException("知识单元不存在或已删除");
        }
        Long knowledgeGroupId = knowledgeUnit.getKnowledgeGroupId();
        if (knowledgeGroupService.getById(knowledgeGroupId) == null) {
            throw new ServiceException("所属知识组不存在或已删除");
        }
        // 白名单更新：SQL 里只 SET 指定字段，请求体里多塞的字段一律忽略
        return this.lambdaUpdate()
                .set(KnowledgeUnit::getKnowledgeUnitName, knowledgeUnit.getKnowledgeUnitName().trim())
                .set(KnowledgeUnit::getKnowledgeGroupId, knowledgeGroupId)
                .set(KnowledgeUnit::getUpdateUserId, SecurityUtils.getUserId())
                .set(KnowledgeUnit::getUpdateTime, LocalDateTime.now())
                .eq(KnowledgeUnit::getId, knowledgeUnit.getId())
                .update();
    }

    // ==================== 外部知识库切片 ====================

    /**
     * 分页查询切片；外部返回的统计是权威值，查询成功顺手刷新本地快照。
     */
    @Override
    public KnowledgeChunkPageResponse pageChunks(Long id, long pageNum, long pageSize, Long userId) {
        KnowledgeUnit knowledgeUnit = this.loadKnowledgeUnit(id);
        String documentId = knowledgeUnit.getDocumentId();
        log.info("开始查询知识单元切片，knowledgeUnitId={}，documentId={}", id, documentId);

        KnowledgeChunkPageResponse result = restClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/knowledge-units/{documentId}/chunks")
                        .queryParam("page_num", pageNum)
                        .queryParam("page_size", pageSize)
                        .build(documentId))
                .retrieve()
                .body(KnowledgeChunkPageResponse.class);

        if (result == null) {
            throw new ServiceException("外部知识系统未返回切片数据");
        }
        this.updateStatistics(id, result.getChunkCount(), result.getTotalTextLength(), userId);
        return result;
    }

    /**
     * chunkId 为 null 走 POST 新增，否则走 PUT 整体替换。
     */
    @Override
    public KnowledgeChunk saveChunk(Long id, String chunkId, KnowledgeChunk chunk, Long userId) {
        KnowledgeUnit knowledgeUnit = this.loadKnowledgeUnit(id);
        String documentId = knowledgeUnit.getDocumentId();
        log.info("开始保存知识单元切片，knowledgeUnitId={}，documentId={}，chunkId={}", id, documentId, chunkId);

        KnowledgeChunk result;
        if (chunkId == null) {
            result = restClient.post()
                    .uri("/knowledge-units/{documentId}/chunks", documentId)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(this.buildChunkRequest(chunk))
                    .retrieve()
                    .body(KnowledgeChunk.class);
        } else {
            result = restClient.put()
                    .uri("/knowledge-units/{documentId}/chunks/{chunkId}", documentId, chunkId)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(this.buildChunkRequest(chunk))
                    .retrieve()
                    .body(KnowledgeChunk.class);
        }

        if (result == null) {
            throw new ServiceException("外部知识系统未返回切片数据");
        }
        this.updateStatistics(id, result.getChunkCount(), result.getTotalTextLength(), userId);
        return result;
    }

    @Override
    public KnowledgeChunk removeChunk(Long id, String chunkId, Long userId) {
        KnowledgeUnit knowledgeUnit = this.loadKnowledgeUnit(id);
        String documentId = knowledgeUnit.getDocumentId();
        log.info("开始删除知识单元切片，userId={}，knowledgeUnitId={}，documentId={}，chunkId={}",
                userId, id, documentId, chunkId);

        KnowledgeChunk result = restClient.delete()
                .uri("/knowledge-units/{documentId}/chunks/{chunkId}", documentId, chunkId)
                .retrieve()
                .body(KnowledgeChunk.class);

        if (result == null) {
            throw new ServiceException("外部知识系统未返回切片数据");
        }
        this.updateStatistics(id, result.getChunkCount(), result.getTotalTextLength(), userId);
        return result;
    }

    /**
     * 外部服务只接受四个业务字段，用 LinkedHashMap 显式构造 JSON，
     * 天然形成白名单：统计字段等其它字段不会被提交。
     */
    private Map<String, Object> buildChunkRequest(KnowledgeChunk chunk) {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("chunk_order", chunk.getChunkOrder());
        request.put("title", chunk.getTitle());
        request.put("parent_title", chunk.getParentTitle());
        request.put("content", chunk.getContent());
        return request;
    }

    /** 刷新本地统计快照：切片数量与文本总长度。 */
    private void updateStatistics(Long knowledgeUnitId, Long chunkCount, Long totalTextLength, Long userId) {
        this.lambdaUpdate()
                .set(KnowledgeUnit::getChunkCount, chunkCount)
                .set(KnowledgeUnit::getTotalTextLength, totalTextLength)
                .set(KnowledgeUnit::getUpdateUserId, userId)
                .set(KnowledgeUnit::getUpdateTime, LocalDateTime.now())
                .eq(KnowledgeUnit::getId, knowledgeUnitId)
                .update();
    }

    /** 查知识单元，不存在直接报业务异常，避免后面拼 URL 时空指针。 */
    private KnowledgeUnit loadKnowledgeUnit(Long id) {
        if (id == null) {
            throw new ServiceException("知识单元ID不能为空");
        }
        KnowledgeUnit knowledgeUnit = this.getById(id);
        if (knowledgeUnit == null) {
            throw new ServiceException("知识单元不存在或已删除");
        }
        return knowledgeUnit;
    }

    /**
     * 逻辑删除知识单元：先清空外部切片，外部成功后才删本地记录。
     * 实体上有 @TableLogic，removeById 执行的是 UPDATE ... SET is_deleted = 1，
     * 记录仍留在库中，列表和详情查询会自动过滤掉。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean deleteKnowledgeUnit(Long id) {
        KnowledgeUnit existing = this.loadKnowledgeUnit(id);
        String documentId = existing.getDocumentId();
        log.info("开始删除知识单元，knowledgeUnitId={}，documentId={}", id, documentId);

        // 先删外部切片；失败就抛异常，本地记录保留，避免出现"档案销了、货物还在"的孤儿切片
        DeleteDocumentChunksResponse chunkResult;
        try {
            chunkResult = restClient.delete()
                    .uri("/knowledge-units/{documentId}/chunks", documentId)
                    .retrieve()
                    .body(DeleteDocumentChunksResponse.class);
        } catch (Exception e) {
            log.error("清空外部切片失败，documentId={}", documentId, e);
            throw new ServiceException("删除失败：清空知识切片时出错");
        }
        log.info("外部切片已清空，documentId={}，deletedCount={}",
                documentId, chunkResult == null ? null : chunkResult.getDeletedCount());

        return this.removeById(id);
    }


    /**
     * 列表与详情共用：补齐知识组名称，并把 MinIO
     * 对象路径拼成可访问的完整 URL。
     */
    private void fillDisplayFields(List<KnowledgeUnit> records) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        this.fillKnowledgeGroupNames(records);
        records.forEach(unit -> unit.setOriginalFileDownloadUrl(

                this.resolveDownloadUrl(unit.getOriginalFileDownloadUrl())));
    }


    /**
     * 一次性查出当前页涉及的知识组，避免逐条查询造成 N+1。
     */
    private void fillKnowledgeGroupNames(List<KnowledgeUnit> records) {
        List<Long> knowledgeGroupIds = records.stream()
                .map(KnowledgeUnit::getKnowledgeGroupId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (knowledgeGroupIds.isEmpty()) {
            return;
        }
        Map<Long, String> knowledgeGroupNameMap = knowledgeGroupService.listByIds(knowledgeGroupIds).stream()
                .collect(Collectors.toMap(KnowledgeGroup::getId, KnowledgeGroup::getKnowledgeGroupName,
                        (existing, ignored) -> existing));
        records.forEach(unit -> unit.setKnowledgeGroupName(
                knowledgeGroupNameMap.get(unit.getKnowledgeGroupId())));
    }

    /**
     * 数据库中保存的是 MinIO 对象路径，对外返回时拼接可访问端点；
     * 空值原样返回，已经是完整 URL 时不重复拼接。
     */
    private String resolveDownloadUrl(String path) {
        if (!StringUtils.hasText(path)) {
            return path;
        }
        if (path.startsWith("http://") || path.startsWith("https://")) {
            return path;
        }
        String endpoint = minioEndpoint == null ? "" : minioEndpoint.replaceAll("/+$", "");
        return endpoint + (path.startsWith("/") ? path : "/" + path);
    }
}
