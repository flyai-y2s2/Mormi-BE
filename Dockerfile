# syntax=docker/dockerfile:1.7

FROM eclipse-temurin:21-jre-alpine

RUN addgroup -S mormi && adduser -S -G mormi mormi

WORKDIR /app

COPY --chown=mormi:mormi build/libs/app.jar /app/app.jar

# Run by the NCP deploy agent on the VM; see deploy/ncp-deploy.sh.
COPY deploy/ncp-deploy.sh /deploy/ncp-deploy.sh

USER mormi

# 9091 is documentation for the Docker-internal Actuator listener. The deploy
# script intentionally publishes neither port on the host.
EXPOSE 8080 9091

ENV JAVA_OPTS=""

ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
