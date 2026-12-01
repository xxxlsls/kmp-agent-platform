# API 文档

> 基础路径：`http://localhost:8080`
> 认证方式：请求头 `Authorization: Bearer <token>`
> 在线文档：启动后访问 `/swagger-ui.html`，分组选择「智能体中台」

## 通用约定

### 统一响应

```json
{
  "code": 200,
  "msg": "操作成功",
  "data": {}
}
```

分页接口返回：

```json
{
  "code": 200,
  "msg": "查询成功",
  "total": 128,
  "rows": []
}
```

| code | 含义 |
| :--- | :--- |
| 200 | 成功 |
| 401 | 未认证或令牌失效 |
| 403 | 无访问权限 |
| 500 | 业务异常 / 服务端错误 |

### 分页参数

| 参数 | 类型 | 说明 |
| :--- | :--- | :--- |
| `pageNum` | int | 页码，从 1 开始 |
| `pageSize` | int | 每页条数 |

---

## 1. 知识组 `/kmp/knowledgeGroup`

| 方法 | 路径 | 权限标识 | 说明 |
| :--- | :--- | :--- | :--- |
| GET | `/list` | — | 分页查询知识组 |
| GET | `/groupOptions` | `kmp:knowledgeGroup:list` | 查询下拉选项（仅 ID、名称、默认标志） |
| GET | `/{id}` | `kmp:knowledgeGroup:query` | 查询知识组详情 |
| POST | `/` | `kmp:knowledgeGroup:add` | 新增知识组 |
| PUT | `/` | `kmp:knowledgeGroup:edit` | 修改知识组 |
| DELETE | `/{id}` | — | 逻辑删除知识组 |

**新增示例**

```json
{
  "knowledgeGroupName": "产品手册",
  "knowledgeGroupDesc": "面向一线客服的产品知识库",
  "isDefault": 1
}
```

**字段约束**

| 字段 | 必填 | 约束 |
| :--- | :--- | :--- |
| `knowledgeGroupName` | 是 | ≤ 100 字符，未删除范围内唯一 |
| `knowledgeGroupDesc` | 否 | ≤ 500 字符 |
| `isDefault` | 是 | 0 否 / 1 是 |

---

## 2. 知识单元 `/kmp/knowledgeUnit`

| 方法 | 路径 | 权限标识 | 说明 |
| :--- | :--- | :--- | :--- |
| GET | `/list` | `kmp:knowledgeUnit:list` | 分页查询知识单元，支持名称模糊 + 知识组精确匹配 |
| GET | `/{id}` | `kmp:knowledgeUnit:query` | 查询知识单元详情 |
| PUT | `/` | `kmp:knowledgeUnit:edit` | 修改名称与所属知识组 |
| DELETE | `/{id}` | `kmp:knowledgeUnit:remove` | 删除知识单元 |
| GET | `/{id}/chunks` | `kmp:knowledgeUnit:query` | 分页查询切片 |
| POST | `/{id}/chunks` | `kmp:knowledgeUnit:add` | 新增切片 |
| PUT | `/{id}/chunks/{chunkId}` | `kmp:knowledgeUnit:edit` | 修改切片 |
| DELETE | `/{id}/chunks/{chunkId}` | `kmp:knowledgeUnit:remove` | 删除切片 |

**列表查询参数**

| 参数 | 类型 | 说明 |
| :--- | :--- | :--- |
| `knowledgeUnitName` | string | 名称模糊匹配 |
| `knowledgeGroupId` | long | 知识组精确匹配 |
| `pageNum` / `pageSize` | int | 分页参数，默认 1 / 10 |

切片操作会同步到外部切片服务，接口不直接操作向量库。

---

## 3. 知识导入任务 `/kmp/knowledgeImportTask`

| 方法 | 路径 | 权限标识 | 说明 |
| :--- | :--- | :--- | :--- |
| GET | `/list` | `kmp:knowledgeImport:list` | 分页查询导入任务 |
| GET | `/duplicate-check` | `kmp:knowledgeImport:list` | 按文件 SHA-256 判重 |
| POST | `/init` | `kmp:knowledgeImport:import` | 初始化导入任务（PENDING） |
| PUT | `/{id}/external-task` | `kmp:knowledgeImport:import` | 绑定外部任务 ID（PROCESSING） |

**判重**

```http
GET /kmp/knowledgeImportTask/duplicate-check?fileSha256=<sha256>
```

```json
{
  "code": 200,
  "data": {
    "duplicate": true,
    "knowledgeUnitId": 1001
  }
}
```

**初始化任务**

```json
{
  "knowledgeGroupId": 1,
  "fileName": "产品操作手册.pdf",
  "fileSha256": "9f86d081884c7d659a2feaa0c55ad015..."
}
```

**绑定外部任务**

```http
PUT /kmp/knowledgeImportTask/12/external-task
```

```json
{
  "externalTaskId": "task_20261201_001"
}
```

绑定成功后由后台轮询任务（默认 5 秒）同步外部处理状态，前端无需主动轮询。

---

## 4. 问题簇 `/kmp/questionCluster`

| 方法 | 路径 | 权限标识 | 说明 |
| :--- | :--- | :--- | :--- |
| GET | `/list` | `kmp:questionCluster:list` | 分页查询问题簇 |
| GET | `/{id}` | `kmp:questionCluster:query` | 查询问题簇详情 |
| POST | `/` | `kmp:questionCluster:add` | 手工新增问题簇 |
| PUT | `/` | `kmp:questionCluster:edit` | 修改标准问题 / 标准答案 |
| DELETE | `/{id}` | `kmp:questionCluster:remove` | 删除问题簇 |
| POST | `/{id}/publish` | `kmp:questionCluster:publish` | 发布为 FAQ |
| POST | `/{id}/unpublish` | `kmp:questionCluster:unpublish` | 下架 FAQ |
| GET | `/faq/recommendations` | `kmp:knowledgeQuery:query` | 热门 FAQ 推荐 |
| GET | `/faq/suggestions` | `kmp:knowledgeQuery:query` | FAQ 输入联想 |
| POST | `/faq/{id}/answer` | `kmp:knowledgeQuery:query` | 点选 FAQ 获取标准答案 |

**热门 FAQ**

```http
GET /kmp/questionCluster/faq/recommendations?itemName=产品操作手册
```

返回当前知识单元下已发布、按热度排序的 FAQ，**不包含答案**。

**输入联想**

```http
GET /kmp/questionCluster/faq/suggestions?keyword=如何
```

**点选答题（幂等）**

```http
POST /kmp/questionCluster/faq/1001/answer
```

```json
{
  "requestId": "req_20261201_8f3a2c"
}
```

`requestId` 在 Redis 中做 30 秒点击去重，前端重试不会重复计数。

---

## 5. 问题簇检测任务 `/kmp/questionCluster/checkTasks`

| 方法 | 路径 | 权限标识 | 说明 |
| :--- | :--- | :--- | :--- |
| POST | `/` | `kmp:questionCluster:check` | 手动创建一次检测批次 |

手动任务提交到单线程有界执行器串行执行；定时任务由 Quartz 调用 `knowledgeQuestionClusterCheckJob`。

**检测结果统计字段**

| 字段 | 说明 |
| :--- | :--- |
| `totalCount` | 本批次扫描问题数 |
| `successCount` | 成功处理数 |
| `failedCount` | 失败数 |
| `skippedCount` | 跳过数 |
| `createdClusterCount` | 新建问题簇数 |
| `matchedClusterCount` | 关联已有问题簇数 |

---

## 6. 查询会话 `/kmp/knowledgeQuerySession`

| 方法 | 路径 | 权限标识 | 说明 |
| :--- | :--- | :--- | :--- |
| GET | `/list` | `kmp:knowledgeQuery:query` | 分页查询当前用户会话 |
| POST | `/` | `kmp:knowledgeQuery:query` | 创建会话索引 |
| DELETE | `/{id}` | `kmp:knowledgeQuery:query` | 删除自己的会话 |
| DELETE | `/all` | `kmp:knowledgeQuery:query` | 清空自己的全部会话 |

**创建会话**

```json
{
  "sessionTitle": "产品咨询-2026-12-01"
}
```

删除接口只允许操作当前登录用户的会话，且「不存在」与「非本人」返回同一提示，不泄露资源是否存在。

---

## 7. 权限标识汇总

| 权限 | 说明 |
| :--- | :--- |
| `kmp:knowledgeGroup:list` / `query` / `add` / `edit` | 知识组管理 |
| `kmp:knowledgeUnit:list` / `query` / `add` / `edit` / `remove` | 知识单元与切片 |
| `kmp:knowledgeImport:list` / `import` | 导入任务 |
| `kmp:questionCluster:list` / `query` / `add` / `edit` / `remove` | 问题簇管理 |
| `kmp:questionCluster:publish` / `unpublish` / `check` | FAQ 发布与检测 |
| `kmp:knowledgeQuery:query` | 问答查询、FAQ 推荐、会话 |

权限在 RuoYi 菜单管理中配置并分配给角色，接口通过 `@PreAuthorize("@ss.hasPermi(...)")` 校验。
