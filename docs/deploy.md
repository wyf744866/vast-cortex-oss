# 部署指南（开源版）

面向通用环境：本机 Docker / 任意 Kubernetes / 裸机 JDK。

## 1. 前置

| 项 | 说明 |
|----|------|
| JDK | 17+（源码构建 / 裸机运行） |
| 数据库 | PostgreSQL 14+（建议带 [pgvector](https://github.com/pgvector/pgvector)） |
| 模型 | 至少一套可达的 OpenAI 兼容 **对话** 接口；知识检索另需 Embedding |
| Docker | 可选；用于镜像与 `docker compose` |

开源版**不附带**产品手册语料；知识用远程登记或外置目录（`VAST_CORTEX_KNOWLEDGE_PATH`）。

## 2. 源码构建

```bash
# 后端（含前端打包进 jar，需本机 Node 20+）
mvn -q verify -DskipITs

# 或只打发行目录（assembly）
./packaging/build-app.sh
```

产物：`packaging/work/app-layer/`（`app/vast-cortex.jar`、`bin/run.sh`、`config/`）。

## 3. Docker 镜像

```bash
./packaging/build-app.sh
IMAGE_TAG=vast-cortex:local ./packaging/build-image.sh

# 推送到自有 Registry（示例）
IMAGE_TAG=ghcr.io/<org>/vast-cortex:0.1.0 PUSH=true ./packaging/build-image.sh
```

镜像**不**烤入含口令的 `.env`；数据库等通过环境变量或挂载 `config/` 注入。

## 4. docker compose（推荐本地试用）

```bash
IMAGE_TAG=vast-cortex:local docker compose up -d
```

默认：

- 控制台：`http://localhost:18085/console/`
- 库：`pgvector/pgvector:pg16`，库名/用户/密码见 `docker-compose.yml`

生产请改密码，并按需挂载自己的 `config/`。

## 5. 裸机运行

1. 准备 PostgreSQL，创建库与用户  
2. 复制 `assembly/config/.env.example` 为运行目录下的 `.env`，填写：

```bash
SPRING_DATASOURCE_URL=jdbc:postgresql://<host>:5432/<db>
SPRING_DATASOURCE_USERNAME=...
SPRING_DATASOURCE_PASSWORD=...
VAST_CORTEX_RAG_VECTOR_BACKEND=pgvector   # 或与库类型一致的其它已支持后端
```

3. 启动：

```bash
cd packaging/work/app-layer
# 或把 .env 放到 config/ 后：
./bin/run.sh
```

## 6. CI

仓库提供 GitHub Actions：`.github/workflows/ci.yml`（`mvn verify` + 前端 `npm run build`）。可按需改为 GitLab CI / 其它 Runner，步骤相同即可。

## 7. 控制台

默认：`http://<host>:18085/console/`  
首次账号见安装说明 / 启动日志提示；生产环境务必修改默认密码。
