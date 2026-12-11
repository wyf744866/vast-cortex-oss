FROM eclipse-temurin:17-jre

ENV TZ=Asia/Shanghai \
    SERVER_PORT=18085

WORKDIR /app

# 仅应用层；禁止烤入含口令的 .env
COPY app-layer/ /app/

RUN chmod +x /app/bin/run.sh \
 && rm -f /app/config/.env

EXPOSE 18085

# run.sh 校验 SPRING_DATASOURCE_*；由挂载的 config/.env 或 -e 注入
ENTRYPOINT ["/app/bin/run.sh"]
