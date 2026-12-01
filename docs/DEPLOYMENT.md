# 部署指南

本文档描述 KMP 智能体中台的本地开发与生产部署方式。

## 1. 部署拓扑

```text
                    ┌──────────────┐
   浏览器 / 问答端 ──►│   Nginx      │
                    └──────┬───────┘
                           │
                    ┌──────▼───────┐
                    │ kmp-admin    │  Spring Boot :8080
                    └──┬───┬───┬───┘
          ┌────────────┘   │   └────────────┐
          ▼                ▼                ▼
      MySQL 8          Redis 7          Milvus 2.4
                                     Elasticsearch 8
                                        MinIO
                                        外部切片服务
```

## 2. 环境要求

| 组件 | 建议版本 | 用途 |
| :--- | :--- | :--- |
| JDK | 17 | 运行时 |
| MySQL | 8.0+ | 业务主数据 |
| Redis | 6+（建议 7） | 缓存、Stream、幂等键 |
| Milvus | 2.4.x | 问题簇向量检索 |
| Elasticsearch | 8.x | FAQ 检索 |
| MinIO | 最新稳定版 | 原始文档存储 |
| 外部切片服务 | 由部署方提供 | 文档解析与切片 |
| 阿里云百炼 | — | Embedding / Rerank / Chat |

> Milvus SDK 固定为 `2.4.11`，与服务端 2.4.x 保持同一版本线；跨大版本升级前需验证兼容性。

## 3. 配置项

所有敏感配置均支持环境变量注入，配置文件中不保存真实密钥。

| 环境变量 | 对应配置 | 说明 |
| :--- | :--- | :--- |
| `MYSQL_USERNAME` | `spring.datasource.druid.master.username` | MySQL 用户名 |
| `MYSQL_PASSWORD` | `spring.datasource.druid.master.password` | MySQL 密码 |
| `REDIS_PASSWORD` | `spring.data.redis.password` | Redis 密码 |
| `TOKEN_SECRET` | `token.secret` | JWT 签名密钥，生产必须修改 |
| `OPENAI_API_KEY` | `spring.ai.openai.api-key` | 百炼兼容模式 Key |
| `DASHSCOPE_API_KEY` | `kmp.qwen.api-key` | Embedding / Rerank Key |
| `KMP_MILVUS_HOST` | `kmp.milvus.host` | Milvus 主机 |
| `KMP_MILVUS_PORT` | `kmp.milvus.port` | Milvus 端口 |
| `KMP_MILVUS_USERNAME` | `kmp.milvus.username` | Milvus 用户名 |
| `KMP_MILVUS_PASSWORD` | `kmp.milvus.password` | Milvus 密码 |
| `DRUID_USERNAME` | Druid 控制台用户名 | 建议生产禁用或改强密码 |
| `DRUID_PASSWORD` | Druid 控制台密码 | 同上 |

非敏感业务参数位于 `application.yml` 的 `kmp.*` 下：

```yaml
kmp:
  knowledge-import:
    poll-interval-ms: 5000     # 导入状态轮询间隔
    batch-size: 100            # 单批处理数量
  question-cluster-check:
    candidate-top-k: 10        # 向量召回条数
    high-score: 0.85           # 高分段阈值
    medium-score: 0.65         # 中分段阈值
  milvus:
    embedding-dimension: 1024
    index-type: IVF_FLAT
    metric-type: COSINE
```

## 4. 部署步骤

### 4.1 初始化数据库

```sql
CREATE DATABASE kmp DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
```

1. 导入若依基础表结构与初始数据。
2. 导入 KMP 业务表结构。
3. 执行增量脚本：

```bash
mysql -u root -p kmp < doc/sql/kmp_question_cluster_check.sql
```

### 4.2 启动依赖服务

各组件可使用 Docker 或已有集群，确保以下端点可达：

| 服务 | 默认地址 |
| :--- | :--- |
| MySQL | `localhost:3307` |
| Redis | `localhost:6379` |
| Milvus | `localhost:19530` |
| Elasticsearch | `localhost:9200` |
| MinIO | `localhost:9000` |
| 外部切片服务 | `localhost:8000` |

地址与端口均可通过 `application.yml` / `application-druid.yml` 调整。

### 4.3 构建

```bash
mvn clean package -DskipTests
```

产物：`ruoyi-admin/target/ruoyi-admin.jar`

### 4.4 启动

```bash
# 前台启动（便于排查）
java -jar ruoyi-admin/target/ruoyi-admin.jar

# 后台运行
nohup java -jar ruoyi-admin/target/ruoyi-admin.jar \
  --spring.profiles.active=druid \
  > logs/app.log 2>&1 &

# Linux 脚本
./ry.sh start
./ry.sh status
./ry.sh stop
```

### 4.5 验证

| 检查项 | 地址 / 方式 |
| :--- | :--- |
| 应用健康 | `http://<host>:8080/` |
| Swagger | `http://<host>:8080/swagger-ui.html` |
| Druid 监控 | `http://<host>:8080/druid`（生产建议关闭） |
| Milvus 集合 | 启动日志中确认 `kmp_question_cluster` 已加载 |
| 定时任务 | 若依「系统监控 → 定时任务」中确认 `knowledgeQuestionClusterCheckJob` |

## 5. 生产检查清单

- [ ] `TOKEN_SECRET` 已替换为高强度随机值（≥ 32 位）
- [ ] `OPENAI_API_KEY` / `DASHSCOPE_API_KEY` 仅通过环境变量或密钥管理服务注入
- [ ] MySQL / Redis / Milvus 使用独立强密码，不使用默认 `root` / `123123` / `milvus`
- [ ] Druid 控制台已关闭或限制来源 IP、修改默认账号
- [ ] `ruoyi.profile` 指向持久化磁盘目录
- [ ] 日志、上传目录、数据库均纳入备份策略
- [ ] 外部切片服务、Milvus、ES 配置健康检查与重试
- [ ] 为 `kmp_knowledge_query_log` 的检测字段建立索引（见增量 SQL）
- [ ] Nginx 配置 HTTPS、请求体大小（默认上传上限 10MB / 单请求 20MB）
- [ ] Quartz 集群模式下确认任务不重复触发

## 6. 常见问题

| 现象 | 排查方向 |
| :--- | :--- |
| 启动报 Milvus 连接失败 | 检查 `KMP_MILVUS_*`、Milvus 服务与网络；确认 SDK 与服务端同为 2.4.x |
| Embedding 调用 401 | `DASHSCOPE_API_KEY` 未注入或已失效 |
| 导入任务一直 PENDING | 检查轮询任务是否开启、外部切片服务是否可达 |
| 问题簇检测任务卡住 | 查看执行器队列与日志；确认 `createManualTask` 未被外层事务包裹 |
| FAQ 搜不到 | 确认问题簇已发布，且 ES 索引 `kmp_faq_question` 可访问 |
| 看板无数据 | 确认 Redis Stream 与消费组 `kmp-dashboard-writer` 正常 |
| SQL 日志过多 | 将 `com.atguigu.kmp.mapper` 日志级别从 `debug` 调整为 `info` |

## 7. 回滚策略

1. 应用层：保留上一版本 jar，回滚时替换并重启。
2. 数据库：增量脚本只新增列与索引，回滚应用通常无需回退表结构；如需回退，请先备份。
3. 向量数据：Milvus 集合可按 `question_cluster_id` 重建，重建期间 FAQ 检索不受影响。
