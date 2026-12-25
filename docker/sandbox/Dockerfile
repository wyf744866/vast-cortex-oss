# VastCortex Agent Docker 沙盒镜像。默认标签与 vast-cortex.agent.sandbox.default-image 一致。
# 构建：docker build -t vastcortex-agent-sandbox:3.13 docker/sandbox
# 运行时只使用本机已 load 的镜像，禁止在线 pull。

FROM node:24-bookworm-slim AS node

FROM python:3.13-slim

# 只拷 Node 运行时，避免整棵 /usr/local 覆盖 python:3.13-slim 自带布局。
COPY --from=node /usr/local/bin/node /usr/local/bin/node
COPY --from=node /usr/local/lib/node_modules /usr/local/lib/node_modules
RUN ln -sf ../lib/node_modules/npm/bin/npm-cli.js /usr/local/bin/npm \
    && ln -sf ../lib/node_modules/npm/bin/npx-cli.js /usr/local/bin/npx \
    && apt-get update \
    && apt-get install -y --no-install-recommends \
        git \
        jq \
        ripgrep \
        curl \
        ca-certificates \
    && rm -rf /var/lib/apt/lists/* \
    && pip install --no-cache-dir \
        pandas==2.2.3 \
        numpy==2.2.1 \
        openpyxl==3.1.5 \
    && groupadd --gid 1000 sandbox \
    && useradd --uid 1000 --gid 1000 --create-home --shell /bin/bash sandbox \
    && mkdir -p /workspace \
    && chown -R 1000:1000 /workspace

USER 1000:1000
WORKDIR /workspace

LABEL org.opencontainers.image.title="vastcortex-agent-sandbox" \
      org.opencontainers.image.version="3.13"
