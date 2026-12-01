<div align="center">

# KMP · 智能体中台

**Knowledge Middle Platform — 面向企业知识问答的智能体中台后端**

把散落的文档变成可检索、可运营、可持续进化的企业知识资产

[![Java](https://img.shields.io/badge/Java-17-ED8B00?style=flat-square&logo=openjdk&logoColor=white)](https://openjdk.org/)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.5.14-6DB33F?style=flat-square&logo=springboot&logoColor=white)](https://spring.io/projects/spring-boot)
[![Spring AI](https://img.shields.io/badge/Spring%20AI-1.1.8-6DB33F?style=flat-square&logo=spring&logoColor=white)](https://spring.io/projects/spring-ai)
[![RuoYi](https://img.shields.io/badge/RuoYi-3.9.2-1E90FF?style=flat-square)](https://gitee.com/y_project/RuoYi-Vue)
[![Milvus](https://img.shields.io/badge/Milvus-2.4-00A1EA?style=flat-square)](https://milvus.io/)
[![MySQL](https://img.shields.io/badge/MySQL-8.0-4479A1?style=flat-square&logo=mysql&logoColor=white)](https://www.mysql.com/)
[![Redis](https://img.shields.io/badge/Redis-7-DC382D?style=flat-square&logo=redis&logoColor=white)](https://redis.io/)
[![Elasticsearch](https://img.shields.io/badge/Elasticsearch-8-005571?style=flat-square&logo=elasticsearch&logoColor=white)](https://www.elastic.co/)
[![License](https://img.shields.io/badge/License-MIT-green?style=flat-square)](LICENSE)

</div>

---

## 📖 项目简介

**KMP（Knowledge Middle Platform，智能体中台）** 是一套面向企业知识问答场景的后端平台。它在 [RuoYi-Vue](https://gitee.com/y_project/RuoYi-Vue) 的企业级权限、菜单、日志与代码生成能力之上，构建了一条完整的知识资产运营链路：

> **文档导入 → 自动切片 → 知识单元管理 → 问题簇挖掘 → FAQ 发布 → 检索推荐 → 效果分析**

平台不只是一个"上传文档 + 向量检索"的 Demo，而是把**知识如何被沉淀、被提问、被运营**作为核心问题：用户每一次真实提问都会进入日志流，系统定时用「向量召回 + 大模型语义确认」把相似问题聚类成**问题簇（Question Cluster）**，运营人员确认后即可一键发布为 **FAQ**，形成越用越准的知识飞轮。

## ✨ 核心能力

| 能力 | 说明 |
| :--- | :--- |
| 🗂️ **知识组管理** | 按业务域组织知识资产，支持默认知识组、逻辑删除、名称唯一性校验与下拉选项 |
| 📄 **知识单元管理** | 管理外部切片系统产出的知识单元，支持分页检索、详情、改名/换组、切片（Chunk）增删改查 |
| 📥 **知识导入任务** | 文件 SHA-256 秒级判重、任务初始化、绑定外部处理任务、定时轮询同步状态，全链路可观测 |
| 🧠 **问题簇智能挖掘** | 定时/手动扫描真实提问 → 千问 Embedding 向量召回 → 高/中/低分段策略 → 大模型二次语义确认 → 自动建簇或关联 |
| 💬 **FAQ 发布与运营** | 问题簇一键发布/下架为 FAQ，支持热门推荐、输入联想、点击答题，曝光/点击/有帮助等指标闭环 |
| 🔍 **FAQ 检索** | Elasticsearch 只存「问题簇 ID + 标准问题」，答案与统计留在 MySQL，检索与业务解耦 |
| 📊 **查询会话与看板** | 查询会话索引、查询日志、FAQ 点击日志经 Redis Stream 异步落库，为知识运营看板提供数据底座 |
| 🔐 **企业级底座** | 基于 RuoYi 的 RBAC 权限、JWT 认证、XSS 防护、操作日志、Druid 监控、Quartz 定时任务 |

## 🏗️ 系统架构

```mermaid
flowchart LR
    subgraph Client["前端 / 调用方"]
        UI["知识运营后台"]
        BOT["智能问答应用"]
    end

    subgraph KMP["KMP 智能体中台（Spring Boot）"]
        API["REST API 层<br/>Controller + 权限校验"]
        SVC["业务服务层<br/>Knowledge / Cluster / FAQ"]
        TASK["调度层<br/>轮询任务 · Quartz 检测"]
        INFRA["基础设施层<br/>Mapper · Client · Config"]
    end

    subgraph Storage["数据与外部服务"]
        MYSQL[("MySQL 8<br/>业务主数据")]
        REDIS[("Redis<br/>缓存 · Stream 日志")]
        MILVUS[("Milvus 2.4<br/>问题簇向量")]
        ES[("Elasticsearch<br/>FAQ 检索")]
        MINIO[("MinIO<br/>原始文件")]
        LLM["阿里云百炼<br/>Embedding / Rerank / Chat"]
        CHUNK["外部切片服务<br/>文档解析与切片"]
    end

    UI --> API
    BOT --> API
    API --> SVC
    TASK --> SVC
    SVC --> INFRA
    INFRA --> MYSQL
    INFRA --> REDIS
    INFRA --> MILVUS
    INFRA --> ES
    INFRA --> MINIO
    INFRA --> LLM
    INFRA --> CHUNK
```

## 🧰 技术栈

| 分层 | 技术选型 |
| :--- | :--- |
| 语言与运行时 | Java 17 |
| 应用框架 | Spring Boot 3.5.14 · Spring AI 1.1.8 |
| 企业底座 | RuoYi 3.9.2（RBAC · JWT · 代码生成 · Quartz） |
| 持久层 | MyBatis-Plus 3.5.17 · MyBatis · PageHelper · Druid |
| 关系数据库 | MySQL 8（逻辑删除 · 乐观统计 · 类型处理器） |
| 缓存与消息 | Redis（缓存 · Stream 消费组 · 幂等锁） |
| 向量数据库 | Milvus 2.4（IVF_FLAT · COSINE · 1024 维） |
| 检索引擎 | Elasticsearch（FAQ 标准问题索引） |
| 对象存储 | MinIO（原始文档可读地址） |
| 大模型能力 | 通义千问：`text-embedding-v4` · `qwen3-rerank` · `qwen3.8-flash` |
| API 文档 | SpringDoc OpenAPI 3（Swagger UI） |
| 构建 | Maven 多模块 |

## 📦 模块结构

```text
kmp-agent-platform
├── ruoyi-admin        # 启动模块：Web 入口、配置、Swagger、全局异常
├── ruoyi-framework    # 框架核心：安全、JWT、拦截器、数据源、AOP
├── ruoyi-system       # 系统管理：用户、角色、菜单、字典、参数
├── ruoyi-common       # 通用工具：常量、异常、注解、工具类
├── ruoyi-quartz       # 定时任务：Quartz 调度
├── ruoyi-generator    # 代码生成器
├── atguigu-kmp        # 智能体中台业务模块（本项目核心）
│   └── src/main/java/com/atguigu/kmp
│       ├── controller  # 知识组 / 知识单元 / 导入任务 / 问题簇 / FAQ / 会话
│       ├── service     # 业务接口与实现
│       ├── client      # Milvus / Qwen Embedding / 语义判断 / ES 客户端
│       ├── task        # 导入轮询、问题簇检测 Quartz 入口
│       ├── mapper      # MyBatis-Plus Mapper
│       ├── entity/dto  # 实体与传输对象
│       └── config      # 线程池、RestClient、MyBatis-Plus 配置
└── doc                # 数据库变更脚本与部署资料
```

## 🚀 快速开始

### 环境要求

| 组件 | 版本 | 是否必需 |
| :--- | :--- | :--- |
| JDK | 17+ | ✅ |
| Maven | 3.8+ | ✅ |
| MySQL | 8.0+ | ✅ |
| Redis | 6+ | ✅ |
| Milvus | 2.4.x | ✅（问题簇向量） |
| Elasticsearch | 8.x | ✅（FAQ 检索） |
| MinIO | 最新版 | ✅（原始文件） |
| 外部切片服务 | — | ✅（知识导入） |
| 阿里云百炼 API Key | — | ✅（Embedding / 语义确认） |

### 1. 克隆仓库

```bash
git clone https://github.com/xxxlsls/kmp-agent-platform.git
cd kmp-agent-platform
```

### 2. 初始化数据库

```bash
# 1) 创建数据库
CREATE DATABASE kmp DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;

# 2) 导入若依基础表结构与 KMP 业务表（按你的环境执行对应 SQL）

# 3) 执行问题簇检测所需的增量脚本
mysql -u root -p kmp < doc/sql/kmp_question_cluster_check.sql
```

> 默认连接：`jdbc:mysql://localhost:3307/kmp`。如端口不同，请修改 `ruoyi-admin/src/main/resources/application-druid.yml` 或通过环境变量覆盖。

### 3. 配置环境变量

复制 `.env.example` 并按需注入。**仓库不包含任何真实密钥**：

```bash
export MYSQL_USERNAME=root
export MYSQL_PASSWORD=your-password
export REDIS_PASSWORD=your-redis-password
export OPENAI_API_KEY=sk-xxxxxxxx          # 百炼兼容模式（Chat）
export DASHSCOPE_API_KEY=sk-xxxxxxxx       # 百炼原生（Embedding / Rerank）
export TOKEN_SECRET=please-change-me
```

### 4. 构建与启动

```bash
# 方式一：Maven 直接启动
mvn clean package -DskipTests
java -jar ruoyi-admin/target/ruoyi-admin.jar

# 方式二：脚本（Windows / Linux）
bin/run.bat        # Windows
./ry.sh start      # Linux
```

启动成功后访问：

- 应用地址：<http://localhost:8080>
- Swagger UI：<http://localhost:8080/swagger-ui.html>（分组选择「智能体中台」）
- Druid 监控：<http://localhost:8080/druid>

### 5. 关键环境变量

| 变量 | 说明 | 默认值 |
| :--- | :--- | :--- |
| `MYSQL_USERNAME` / `MYSQL_PASSWORD` | MySQL 账号 | `root` / `root` |
| `REDIS_PASSWORD` | Redis 密码 | `123123` |
| `TOKEN_SECRET` | JWT 签名密钥 | 内置占位值（生产必须覆盖） |
| `OPENAI_API_KEY` | 百炼兼容模式 API Key | 空 |
| `DASHSCOPE_API_KEY` | 百炼 Embedding / Rerank Key | 空 |
| `KMP_MILVUS_HOST` / `KMP_MILVUS_PORT` | Milvus 地址 | `localhost` / `19530` |
| `KMP_MILVUS_USERNAME` / `KMP_MILVUS_PASSWORD` | Milvus 账号 | `root` / `milvus` |
| `DRUID_USERNAME` / `DRUID_PASSWORD` | Druid 控制台账号 | `ruoyi` / `123456` |

## 🔄 核心流程

### 知识导入

```mermaid
sequenceDiagram
    participant U as 运营人员
    participant K as KMP 平台
    participant C as 外部切片服务
    participant M as MySQL / MinIO

    U->>K: 上传文件 / 提交 SHA-256 判重
    K-->>U: 返回是否重复
    U->>K: 初始化导入任务（PENDING）
    K->>M: 写入任务记录
    U->>K: 绑定外部任务 ID（PROCESSING）
    loop 定时轮询（默认 5s）
        K->>C: 查询任务状态
        C-->>K: 处理中 / 成功 / 失败
    end
    K->>M: 回写状态、耗时、失败原因
    K->>M: 生成知识单元与切片索引
```

### 问题簇智能挖掘

```mermaid
flowchart TD
    A["扫描时间窗口内待检测提问"] --> B["按知识单元分组"]
    B --> C["调用 text-embedding-v4 生成向量"]
    C --> D["Milvus 召回 Top-K 相似问题簇"]
    D --> E{"相似度 ≥ 0.85 ?"}
    E -- 是 --> F["直接关联到已有问题簇"]
    E -- 否 --> G{"相似度 ≥ 0.65 ?"}
    G -- 是 --> H["千问二次语义确认"]
    H -- 同一意图 --> F
    H -- 不同意图 --> I["新建问题簇"]
    G -- 否 --> I
    F --> J["回写日志状态与批次统计"]
    I --> J
    J --> K["运营确认后发布为 FAQ"]
```

阈值与 Top-K 均可在 `application.yml` 的 `kmp.question-cluster-check` 下调整。

## 🔌 接口速览

| 模块 | 方法 | 路径 | 说明 |
| :--- | :--- | :--- | :--- |
| 知识组 | GET | `/kmp/knowledgeGroup/list` | 分页查询知识组 |
| 知识组 | GET | `/kmp/knowledgeGroup/groupOptions` | 知识组下拉选项 |
| 知识组 | POST / PUT / DELETE | `/kmp/knowledgeGroup`、`/{id}` | 新增 / 修改 / 删除 |
| 知识单元 | GET | `/kmp/knowledgeUnit/list` | 分页查询知识单元 |
| 知识单元 | GET / POST / PUT / DELETE | `/kmp/knowledgeUnit/{id}/chunks` | 切片管理 |
| 导入任务 | GET | `/kmp/knowledgeImportTask/duplicate-check` | 文件摘要判重 |
| 导入任务 | POST / PUT | `/kmp/knowledgeImportTask/init`、`/{id}/external-task` | 建任务 / 绑定外部任务 |
| 问题簇 | GET | `/kmp/questionCluster/list` | 分页查询问题簇 |
| 问题簇 | POST | `/kmp/questionCluster/{id}/publish` | 发布为 FAQ |
| 问题簇 | GET | `/kmp/questionCluster/faq/recommendations` | 热门 FAQ 推荐 |
| 问题簇 | GET | `/kmp/questionCluster/faq/suggestions` | FAQ 输入联想 |
| 问题簇 | POST | `/kmp/questionCluster/faq/{id}/answer` | 点选 FAQ 获取答案 |
| 检测任务 | POST | `/kmp/questionCluster/checkTasks` | 手动触发问题簇检测 |
| 查询会话 | GET / POST / DELETE | `/kmp/knowledgeQuerySession` | 会话索引管理 |

完整接口说明见 [docs/API.md](docs/API.md)，或启动后查看 Swagger UI。

```bash
# 示例：查询知识组列表
curl -X GET "http://localhost:8080/kmp/knowledgeGroup/list?pageNum=1&pageSize=10" \
  -H "Authorization: Bearer <your-token>"
```

## 💡 工程设计亮点

- **配置外部化**：数据库、Redis、JWT、大模型密钥全部支持环境变量注入，仓库零明文密钥。
- **逻辑删除统一治理**：实体使用 MyBatis-Plus `@TableLogic`，查询自动过滤、删除自动改写，避免物理删除误伤。
- **异步日志落库**：查询日志与 FAQ 点击日志先写入 Redis Stream，再由消费组批量落库，削峰填谷。
- **幂等设计**：FAQ 点击按 `requestId` 在 Redis 做 30 秒去重；导入任务绑定使用条件更新防止重复推进。
- **并发安全**：问题簇检测手工任务使用单线程有界线程池，避免并发建簇导致计数错乱。
- **失败可恢复**：大模型调用失败时宁可不合并，也不错误合并；任务失败记录原因并支持重跑。
- **外部依赖隔离**：Milvus、ES、切片服务均通过独立 Client + 超时配置接入，故障不扩散到主链路。

## 📚 文档索引

| 文档 | 内容 |
| :--- | :--- |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | 架构设计、数据模型、核心流程与关键取舍 |
| [docs/API.md](docs/API.md) | 智能体中台全部 REST 接口清单 |
| [docs/DEPLOYMENT.md](docs/DEPLOYMENT.md) | 部署指南、依赖服务编排与生产检查清单 |
| [CONTRIBUTING.md](CONTRIBUTING.md) | 分支规范、提交规范与开发约定 |
| [CHANGELOG.md](CHANGELOG.md) | 版本变更记录 |

## 🗺️ Roadmap

- [ ] 知识图谱与实体关系抽取
- [ ] 多轮对话上下文管理与意图追踪
- [ ] FAQ 自动生成与人工审核工作流
- [ ] 检索效果自动评测（Recall / MRR / NDCG）
- [ ] 多租户与知识库级隔离
- [ ] 容器化一键部署（Docker Compose / K8s）

## 🤝 贡献

欢迎提交 Issue 与 Pull Request。请先阅读 [CONTRIBUTING.md](CONTRIBUTING.md)。

## 📄 许可证

本项目基于 [MIT License](LICENSE) 开源。

## 🙏 致谢

- [RuoYi-Vue](https://gitee.com/y_project/RuoYi-Vue) — 企业级后台管理底座
- [Spring AI](https://spring.io/projects/spring-ai) — 大模型应用开发框架
- [Milvus](https://milvus.io/) — 高性能向量数据库
- [阿里云百炼](https://bailian.console.aliyun.com/) — 通义千问模型能力

---

<div align="center">

**如果这个项目对你有帮助，欢迎点一个 ⭐ Star**

</div>
