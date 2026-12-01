# 架构设计

本文档说明 KMP 智能体中台的分层结构、核心模块、数据模型与关键设计取舍。

## 1. 总体定位

KMP 不是一个独立的 Web 应用，而是挂载在 RuoYi 多模块工程中的**业务中台模块**（`atguigu-kmp`）。它复用若依的认证、权限、菜单、日志与定时任务能力，专注于知识资产的加工与运营。

```text
┌─────────────────────────────────────────────────────────────┐
│                        ruoyi-admin                          │
│              Web 入口 / 配置 / Swagger / 全局异常             │
└───────────────┬─────────────────────────────────────────────┘
                │ 依赖
┌───────────────▼───────────────┐   ┌─────────────────────────┐
│        atguigu-kmp            │   │  ruoyi-framework/system │
│  controller → service → mapper│   │  安全 / RBAC / 日志 / 调度 │
└───────┬───────────┬───────────┘   └─────────────────────────┘
        │           │
        │           └──────────────► client（Milvus / Qwen / ES / 切片服务）
        │
        └──────────────────────────► entity / dto / mapper（MyBatis-Plus）
```

## 2. 分层职责

| 层 | 包 | 职责 | 约束 |
| :--- | :--- | :--- | :--- |
| 接口层 | `controller` | 参数校验、权限注解、返回 `AjaxResult` / `TableDataInfo` | 不写业务逻辑 |
| 业务层 | `service` / `service.impl` | 事务边界、领域规则、幂等与状态机 | 不直接拼 SQL |
| 客户端层 | `client` | 封装 Milvus、百炼、Elasticsearch、外部切片服务 | 统一超时与异常转换 |
| 调度层 | `task` | 定时轮询、Quartz 任务入口 | 只做触发，不承载业务 |
| 持久层 | `mapper` | MyBatis-Plus Mapper 与自定义 XML | 复杂查询放 XML |
| 配置层 | `config` | 线程池、RestClient、分页插件、业务参数 | 配置集中管理 |

## 3. 核心模块

### 3.1 知识资产

| 模块 | 实体 | 说明 |
| :--- | :--- | :--- |
| 知识组 | `KnowledgeGroup` → `kmp_knowledge_group` | 业务域划分，支持默认组与逻辑删除 |
| 知识单元 | `KnowledgeUnit` → `kmp_knowledge_unit` | 一份文档的切片集合，关联知识组与外部 `documentId` |
| 导入任务 | `KnowledgeImportTask` → `kmp_knowledge_import_task` | 记录 PENDING → PROCESSING → SUCCESS/FAILED 状态机 |

**导入一致性设计**

1. 前端先提交文件 SHA-256，后端在未删除的知识单元中判重，避免重复入库。
2. 任务初始化后仅允许在 `PENDING` 且 `external_task_id` 为空时绑定外部任务，条件更新天然防止并发重复绑定。
3. `KnowledgeImportPollingTask` 按 `fixedDelay` 轮询，单条失败只记录日志，不阻断同批次其它任务。

### 3.2 问题簇挖掘

问题簇是「同一咨询意图的问题集合」，是 FAQ 的候选池。

**检测流水线**

```text
待检测日志
   │  按知识单元分组
   ▼
Embedding（text-embedding-v4，1024 维）
   │
   ▼
Milvus 召回 Top-K（默认 10，限定同一知识单元）
   │
   ├─ score ≥ 0.85 ─────────────► 直接关联
   ├─ 0.65 ≤ score < 0.85 ──────► 千问二次语义确认 ──► 关联 / 新建
   └─ score < 0.65 ─────────────► 新建问题簇
```

**关键取舍**

- **分段策略**：高分段直接命中以降低大模型调用成本；低分段直接新建以保证召回纯度；只有中分段才调用大模型。
- **宁可多建，不可错并**：语义确认调用失败或解析失败时返回 `false`，宁可在问题管理页人工合并，也不把不同意图合并。
- **单线程执行器**：手工检测任务使用 `core = max = 1` 的有界线程池，避免并发建簇与计数竞争。
- **事务边界**：`createManualTask` 故意不加事务——先插 PENDING 记录再投递线程池，worker 立即读取该记录；若插入未提交，worker 将读到 `null` 导致任务永久卡住。
- **时区固定**：业务时间统一使用 `Asia/Shanghai`，避免容器时区导致「上一整点」计算错误。

### 3.3 FAQ 发布与检索

```text
问题簇 ──发布──► MySQL（答案、状态、统计） 
             └─► Elasticsearch（仅 问题簇ID + 标准问题）
```

- **职责分离**：ES 只承担检索，答案、曝光、点击、有帮助等数据保留在 MySQL。
- **热度分**：`hotScore` 由关联次数、点击、曝光、有帮助/无帮助、拒答等指标综合计算，推荐接口按热度排序。
- **点击幂等**：`POST /faq/{id}/answer` 携带 `requestId`，Redis 键 `kmp:faq:click:{requestId}` 做 30 秒去重，覆盖前端重试窗口。

### 3.4 查询日志与看板

查询日志与 FAQ 访问日志不直接写库，而是先进入 Redis Stream：

```text
业务请求 ──► Redis Stream ──► 消费组 kmp-dashboard-writer ──► 批量落库
```

- 削峰：高并发问答流量不会直接冲击 MySQL。
- 可靠：消费组 + pending 列表 + 最大重试次数，消费失败可重投。
- 可控：批量大小、阻塞时长、Stream 最大长度均可配置。

## 4. 数据模型

| 表 | 说明 | 关键字段 |
| :--- | :--- | :--- |
| `kmp_knowledge_group` | 知识组 | `knowledge_group_name`、`is_default`、`is_deleted` |
| `kmp_knowledge_unit` | 知识单元 | `document_id`、`knowledge_group_id`、`chunk_count` |
| `kmp_knowledge_import_task` | 导入任务 | `task_status`、`external_task_id`、`file_sha256` |
| `kmp_knowledge_question_cluster` | 问题簇 | `standard_question`、`standard_answer`、`status`、`hot_score` |
| `kmp_knowledge_question_cluster_check_task` | 检测批次 | `trigger_type`、`range_start_time`、`total_count`、`created_cluster_count` |
| `kmp_knowledge_query_log` | 查询日志 | `request_id`、`cluster_check_status`、`question_cluster_id` |
| `kmp_knowledge_query_session` | 查询会话 | `session_title`、`create_user_id` |
| `kmp_knowledge_faq_log` | FAQ 访问日志 | `request_id`、`question_cluster_id`、`visit_time` |

**通用约定**

- 主键：`BIGINT AUTO_INCREMENT`
- 逻辑删除：`is_deleted`（0 正常，1 删除）
- 审计字段：`create_user_id`、`create_time`、`update_user_id`、`update_time`
- 复杂 JSON 字段（如 `recent_questions`）通过自定义 `TypeHandler` 映射为 `List`

### Milvus Collection

集合 `kmp_question_cluster` 只有四个字段：

| 字段 | 类型 | 说明 |
| :--- | :--- | :--- |
| `question_cluster_id` | INT64（主键） | 问题簇 ID |
| `knowledge_unit_id` | INT64 | 知识单元 ID，用于过滤 |
| `item_name` | VARCHAR | 知识单元名称，用于过滤 |
| `embedding` | FLOAT_VECTOR(1024) | 标准问题向量 |

索引：`IVF_FLAT`，度量：`COSINE`。应用启动时自动检查集合、索引与加载状态。

## 5. 配置与可观测性

| 配置项 | 位置 | 说明 |
| :--- | :--- | :--- |
| 数据源 | `application-druid.yml` | 主从、连接池、慢 SQL、Druid 控制台 |
| 业务参数 | `application.yml` → `kmp.*` | 轮询间隔、检测阈值、Milvus、Qwen、ES |
| 日志 | `logback.xml` | 控制台 + 文件，按级别拆分 |
| SQL 日志 | `application.yml` | `com.atguigu.kmp.mapper: debug` |
| 接口文档 | SpringDoc | 分组「智能体中台」，扫描 `com.atguigu.kmp.controller` |

## 6. 扩展点

- **新增知识源**：实现新的 `client` 并按 `KnowledgeUnit` 模型落库。
- **替换大模型**：`KnowledgeQwenEmbeddingClient` / `KnowledgeQuestionSemanticClient` 面向接口扩展，可切换其它 Embedding / Chat 服务。
- **替换向量库**：`KnowledgeQuestionClusterVectorService` 抽象了向量写入与召回，当前实现基于 Milvus。
- **新增运营指标**：在 `KnowledgeQuestionCluster` 增加统计字段，并在热度分计算中加权。
