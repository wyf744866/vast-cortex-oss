# VastCortex

> VastCortex（海量智能中枢）是可私有化部署的 Agent 基础设施管理平台：统一装配模型、知识库、MCP 与 Skill；提供 OpenAI 兼容对话网关，以及自建编排智能体（控制台会话 + AG-UI / Agent Protocol）。上层应用复用装配与推理，业务 Agent 仍各自建设。

协议：[Apache License 2.0](LICENSE) · 版权：[NOTICE](NOTICE)

产品介绍：**[在线预览](https://wyf744866.github.io/vast-cortex-oss/产品介绍-海量智能中枢.html)** · [Markdown](docs/产品介绍-海量智能中枢.md)

## 产品概述

私有化环境里落地 Agent，模型、知识、工具与智能体若仍由各产品各自建设，常见问题是：

- 上游接入与密钥多套并存，难统一治理与更换
- 配置散落在各类环境文件中，改一处容易漏别处
- 新场景难以复用已有装配，重复对接成本高

VastCortex 作为端侧 AI 中枢，现场部署一套即可复用：

- **装配**：模型（供应商 → 目录 → 系统别名）、知识库、MCP、评测、Skill 在同一控制台登记与启停
- **对话网关**：OpenAI 兼容对话网关，按系统别名转发上游模型
- **编排 Agents**：自建智能体（模型 / Skill / 工具 / 知识 / MCP）；控制台对话；对外 AG-UI / Agent Protocol
- **接入分流**：可拉 runtime 后自行直连检索 / MCP；也可只调编排协议，流量不必全部经中枢转发

面向私有云 / 机房 / 专有网络：模型可插拔，连接按配置启停；知识库可登记远程服务，也可走本进程向量索引。

## 核心价值

### 1. 一套中枢，避免重复建设

模型、知识、MCP、Skill 与编排智能体集中装配。上层走网关、拉 runtime，或调编排协议即可，不必每加一个场景再对接一遍上游。

### 2. 登记与调用分离

对话上游密钥留在中枢。检索与 MCP 可只登记连接，由使用方直连，中枢不代理；需要模型时由中枢调用已绑定的系统对话模型。

### 3. 私有化优先

配置与任务态落在部署侧：模型走 OpenAI 兼容接口，可替换、可关闭；数据库推荐 **Vastbase**（亦兼容 PostgreSQL / pgvector）；不绑定公有云厂商。

### 4. 与业务执行面分开

中枢负责装配、网关与编排智能体运行时；具体业务能力仍由上层应用承接。本仓 Agents 与上层业务 Agent 双轨并行，互不替代。

## 架构定位

```text
┌──────────────────────────────────────────────────────────────┐
│  控制台 · Agents 会话 · 对话网关 · AG-UI/Protocol              │
└─────────────────────────────┬────────────────────────────────┘
                              │
                              ▼
┌──────────────────────────────────────────────────────────────┐
│  VastCortex Runtime                                          │
│  模型 · 知识 · Skill · MCP · 编排 Agent                      │
└─────────────────────────────┬────────────────────────────────┘
                              │
                              ▼
┌──────────────────────────────────────────────────────────────┐
│  Vastbase / PG · 客户侧模型网关 · 上层应用 API                 │
└──────────────────────────────────────────────────────────────┘
```

控制台与业务接入共用同一 Runtime；通用会话编排走 Harness。

## 当前能力

- **模型与网关**：供应商 / 目录 / 系统别名；OpenAI 兼容对话网关，只认已登记别名（如 `default` / `vision`）
- **连接登记与拉取**：远程知识（如 RAGFlow）、MCP、评测（如 Langfuse）；业务拉 runtime 快照后自行调用，中枢不代理
- **知识库**：远程知识登记；可选本进程向量索引（语料外置，仓库不附带内置手册）；可绑定到编排 Agent
- **Skill**：内置只读；自定义支持上传 / 手录与启停，禁止同名覆盖内置
- **编排 Agents**：自建智能体；控制台对话；对外 AG-UI / Agent Protocol（业务 API Key，可选终端用户头）
- **管理面与交付**：多用户三角色 JWT；同源 `/console/`；Flyway；源码构建 / Docker 镜像 / `docker compose`

路径与字段细节见 [安装与操作手册](docs/manual.md) 与产品介绍。

## 模块结构

| 模块 | 作用 |
|------|------|
| `vast-cortex-common` | 公共异常、工具；解环用的跨层契约 |
| `vast-cortex-platform` | 鉴权、API Key、评测登记、Runtime Bundle、探活调度 |
| `vast-cortex-llm` | 供应商、模型目录、系统模型、对话网关、加密与推理连接 |
| `vast-cortex-rag` | 远程知识登记；本进程检索、语料与向量索引 |
| `vast-cortex-mcp` | MCP 端点登记（`http` / `sse`） |
| `vast-cortex-agent` | Harness、编排智能体、Skill 仓库、控制台会话与对外协议 |
| `vast-cortex-web` | 控制台 SPA（Vue 3），产物进 jar 的 `/console/` |
| `vast-cortex-bootstrap` | 启动入口、HTTP API、管理面 REST、Flyway 与发行打包 |

根 `pom` 聚合版本与构建；`bootstrap` 直接依赖 `platform` / `agent` / `web`。

## 环境要求

### 基础要求

- JDK 17
- Maven 3.9+
- 数据库：**推荐 Vastbase**；亦可用 PostgreSQL（本进程向量索引时建议带 pgvector）

开源版**不附带**仓内 `knowledge/` 语料。本地 RAG 可通过 `vast-cortex.rag.knowledge-path` 指向外置目录；也可用远程知识登记，不依赖随仓手册。

### 数据库要求

项目默认依赖数据库作为启动前置条件，配置、任务态和 RAG 元数据都以数据库为真源：

- `spring.datasource.url`
- `spring.datasource.username`
- `spring.datasource.password`

Flyway 默认使用 schema：

- `vast_cortex`

### 模型要求

模型通过 OpenAI 兼容接口接入。若未配置可用模型，服务可以按设计选择关闭部分 AI 能力，但数据库依赖仍是强前提。

### 向量检索要求

RAG 向量后端通过 `vast-cortex.rag.vector.backend` 显式选择：

- **推荐**：`vastbase`（对接 Vastbase）
- 本地试用 / 纯 PG：`pgvector`

## 快速启动

### Docker 快速启动

需要 Docker Engine 与 Compose v2。首次启动前复制环境模板（默认账号与数据库口令仅用于本地）：

```bash
cp .env.example .env
docker compose up -d --build
```

也可以：

```bash
make up
make down
```

启动后：

- 控制台：http://localhost:18085/console/
- 健康检查：`GET http://localhost:18085/api/v1/health`
- 默认账号 `admin` / `admin123`

向量后端使用 Compose 中的 `pgvector/pgvector:pg16`。开源版不附带内置 `knowledge/` 语料，镜像内会创建空的 `/app/knowledge`，需要时再挂载外置目录。停止并保留数据用 `docker compose down`；连同数据卷一起删除用 `docker compose down -v`。

### 方式一：本地开发运行

1. 准备数据库，并确保可连通
2. 配置 `SPRING_DATASOURCE_URL` / `SPRING_DATASOURCE_USERNAME` / `SPRING_DATASOURCE_PASSWORD`
3. 配置 JWT 签名密钥与 LLM 加密主密钥
4. 根据需要配置模型与向量后端
5. 启动 `vast-cortex-bootstrap`

常用最小环境变量：

```bash
export SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/postgres
export SPRING_DATASOURCE_USERNAME=postgres
export SPRING_DATASOURCE_PASSWORD=postgres
export VAST_CORTEX_RAG_VECTOR_BACKEND=vastbase   # 本地 compose 试用可改为 pgvector
```

编译：

```bash
mvn clean compile
```

### 方式二：发行包运行

先打包：

```bash
mvn clean package
```

默认会构建前端控制台（需 Node）。内网无法直连 nodejs.org / npmjs 时，可改下载根与 registry（npmmirror 示例）：

```bash
mvn clean package \
  -Dnode.download.root=https://npmmirror.com/mirrors/node/ \
  -Dnpm.download.root=https://registry.npmmirror.com/npm/-/ \
  -Dnpm.registry.url=https://registry.npmmirror.com
```

若已预构建静态资源、希望跳过 Maven 内 npm（例如内网无 Node 下载），**不要**再 `clean`（会删掉 `target/classes/static/console`）：

```bash
cd vast-cortex-web && npm ci && npm run build
cd .. && mvn -Dskip.npm=true package
```

错误示例（自毁前提）：`mvn -Dskip.npm=true clean package` —— `clean` 清掉预构建产物后跳过 npm，打包结果会缺控制台；`vast-cortex-web` 的 `prepare-package` 会因此 **fail-fast**。

发行包目录包含：

- `app/vast-cortex.jar`
- `config/`
- `bin/run.sh`

运行：

```bash
./bin/run.sh
```

`run.sh` 会检查以下关键环境变量是否存在：

- `SPRING_DATASOURCE_URL`
- `SPRING_DATASOURCE_USERNAME`
- `SPRING_DATASOURCE_PASSWORD`

## 核心配置

项目配置前缀统一为：

```text
vast-cortex.*
```

核心配置域如下：

| 配置前缀 | 说明 |
|----------|------|
| `vast-cortex.auth.*` | 控制台登录 JWT 签名密钥等 |
| `vast-cortex.llm.*` | 模型接入、主密钥、超时、Embedding 重试等 |
| `vast-cortex.rag.*` | 知识库路径、向量后端、检索参数、索引构建参数 |
| `vast-cortex.agent.*` | Agent 宿主身份头、缺省租户、工作区、AgentScope 表名、会话历史保留量、会话输出预算、Docker 沙盒 |

重点配置项示例：

| 配置项 | 说明 |
|--------|------|
| `vast-cortex.auth.jwt-secret` | 可选；为空则首启写入 `vc_auth_secret`（id=`jwt`） |
| `vast-cortex.llm.crypto-key` | 可选；为空则首启写入 `vc_auth_secret`（id=`llm-crypto`，AES-256） |
| `vast-cortex.rag.vector.backend` | 向量后端，推荐 `vastbase`；本地 compose 可用 `pgvector` |
| `vast-cortex.rag.knowledge-path` | 外置知识目录 |
| `vast-cortex.agent.chat.max-tokens` | 会话（AgentScope）LLM 输出预算，语义同上 |
| `vast-cortex.agent.sandbox.enabled` | Docker 沙盒站点开关，默认 `false`；镜像须事先 `docker load` |

## 构建与打包

### 模块编译

```bash
mvn clean compile
```

### 打包

```bash
mvn clean package
```

### 跳过测试快速验证

```bash
mvn -DskipTests clean compile
```

### 应用层与镜像

```bash
# 打出 app-layer（jar + bin + config）
./packaging/build-app.sh

# 本地镜像（默认 vast-cortex:local）
IMAGE_TAG=vast-cortex:local ./packaging/build-image.sh

# 推送到自有 Registry
IMAGE_TAG=ghcr.io/<org>/vast-cortex:0.1.0 PUSH=true ./packaging/build-image.sh
```

本地试用（compose 默认 PostgreSQL/pgvector + 应用；生产推荐 Vastbase）：

```bash
IMAGE_TAG=vast-cortex:local docker compose up -d
```

详细步骤见 [docs/deploy.md](docs/deploy.md)。CI 使用 GitHub Actions（`.github/workflows/ci.yml`）。

## 项目目录

```text
.
├── .github/workflows/         GitHub Actions CI
├── assembly/                  发行包脚本与配置
├── packaging/                 build-app / build-image / Dockerfile
├── Dockerfile                 多阶段镜像（前端 + Maven + JRE）
├── docker-compose.yml         本地 pgvector + 应用编排
├── Makefile                   Docker 常用目标
├── docker/sandbox/            Agent Docker 沙盒离线镜像
├── docs/                      产品介绍与部署说明
├── vast-cortex-common/        公共模块
├── vast-cortex-platform/      鉴权、评测、Runtime Bundle、探活调度
├── vast-cortex-llm/           供应商、模型目录、系统模型与模型网关
├── vast-cortex-rag/           远程知识库连接 + 知识检索与向量索引
├── vast-cortex-mcp/           MCP 服务器端点登记
├── vast-cortex-agent/         编排智能体、Skill、会话与对外协议
├── vast-cortex-web/           控制台（Vue 3 SPA）
├── vast-cortex-bootstrap/     启动、API、管理面、Flyway 与发行打包
└── pom.xml                    根聚合工程
```

### 控制台

```text
http://<host>:18085/console/
```

默认账号 `admin` / `admin123`（生产务必改密）。仍为默认密码时，登录与 `GET /api/v1/admin/me` 会带 `passwordChangeRecommended: true`（仅提示）。改密：`POST /api/v1/admin/me/password`（JWT，`oldPassword` + `newPassword`，6–72 UTF-8 字节且不可与旧密码相同）；成功后当前 JWT 失效。侧栏含总览、Agents、模型、Skill、知识库、MCP、评测、API Keys 与「测一测」。业务调用（网关、runtime 拉取、编排协议）使用控制台签发的 API Key。

**网关运维**：经本服务 OpenAI 兼容网关的对话，在升级/重启时会中断；已拉取的检索 / MCP / 推理连接仍可直连。

本地前端开发：

```bash
cd vast-cortex-web
npm install
npm run dev
```

Vite 将 `/api` 代理到 `http://localhost:18085`。

## 文档索引

- **产品介绍**：[在线预览](https://wyf744866.github.io/vast-cortex-oss/产品介绍-海量智能中枢.html) · [Markdown](docs/产品介绍-海量智能中枢.md) · [源码 HTML](docs/产品介绍-海量智能中枢.html)
- **部署**：[docs/deploy.md](docs/deploy.md)
- 安装与操作：[docs/manual.md](docs/manual.md)（若仓库提供）

## 当前状态

开源版提供模型网关、连接探活、Skill 管理、编排 Agents（控制台 + AG-UI / Protocol）及源码构建 / 打包能力。不附带产品手册语料与商业改写垂直能力；知识侧以远程登记或外置语料为主。

## 开源协议与署名

本项目以 Apache-2.0 协议开源。

| 文件 | 说明 |
|------|------|
| [LICENSE](LICENSE) | Apache License, Version 2.0 全文 |
| [NOTICE](NOTICE) | 项目署名与许可声明 |

使用、修改与再分发须遵守 Apache-2.0。贡献代码默认按相同协议授权给本项目。第三方依赖保留各自原许可证，以各组件上游为准。
