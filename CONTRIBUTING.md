# 贡献指南

感谢你对 KMP 智能体中台的关注。欢迎通过 Issue 反馈问题、通过 Pull Request 提交改进。

## 开发环境

1. JDK 17、Maven 3.8+
2. 本地启动 MySQL、Redis、Milvus、Elasticsearch、MinIO 与外部切片服务
3. 按 [docs/DEPLOYMENT.md](docs/DEPLOYMENT.md) 完成数据库初始化
4. 配置环境变量（参考 `.env.example`），确保未将任何密钥写入配置文件

## 分支规范

| 分支 | 用途 |
| :--- | :--- |
| `main` | 稳定分支，保持可构建、可运行 |
| `feature/<name>` | 新功能，例如 `feature/faq-auto-audit` |
| `fix/<name>` | 缺陷修复，例如 `fix/cluster-count-race` |
| `docs/<name>` | 文档更新 |

## 提交规范

采用 [Conventional Commits](https://www.conventionalcommits.org/)：

```text
<type>(<scope>): <subject>

<body>

<footer>
```

| type | 说明 |
| :--- | :--- |
| `feat` | 新功能 |
| `fix` | 修复缺陷 |
| `refactor` | 重构（不改变外部行为） |
| `perf` | 性能优化 |
| `docs` | 文档 |
| `test` | 测试 |
| `chore` | 构建、依赖、脚本 |

示例：

```text
feat(cluster): 支持按知识组维度过滤向量召回
fix(import): 修复重复绑定外部任务的状态覆盖问题
docs(readme): 补充问题簇检测流程图
```

## 代码约定

- 保持分层：Controller 不写业务逻辑，Service 不直接拼接 SQL。
- 新增表统一包含 `is_deleted`、`create_user_id`、`create_time`、`update_user_id`、`update_time`。
- 查询走 MyBatis-Plus 逻辑删除，禁止物理删除业务数据。
- 外部调用必须设置连接超时与读取超时，并记录可定位的日志。
- 涉及状态流转的更新使用条件更新，避免并发覆盖。
- 公开接口必须补充权限注解 `@PreAuthorize("@ss.hasPermi(...)")`。
- 新增配置项必须提供合理的默认值，敏感配置必须通过环境变量注入。

## 提交前检查

```bash
mvn clean package -DskipTests   # 保证可构建
git diff                        # 确认没有提交密钥、本地路径、临时文件
```

## Pull Request

1. 从 `main` 拉出新分支。
2. 提交信息清晰描述「做了什么、为什么」。
3. PR 描述包含：变更内容、影响范围、验证方式、关联 Issue。
4. 涉及数据库变更时，同时提交 `doc/sql/` 下的增量脚本。
5. 涉及接口变更时，同步更新 `docs/API.md`。

## 安全

- 不要在 Issue、PR、日志或截图中暴露 API Key、数据库密码、内网地址。
- 发现安全问题时请不要公开提交 Issue，先联系维护者。
