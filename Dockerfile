# Образ приложения: ТОЛЬКО запуск готового jar.
#
# Сборка Maven здесь не выполняется: на сервере (2 vCPU / 2 ГБ RAM) собирать нельзя.
# jar собирается локально (deploy/push.sh: ./mvnw -DskipTests package) и копируется
# в контекст сборки под именем warehouse.jar.
#
# Сборка:  docker build -t warehouse-app:latest .
# Или через compose: docker compose -f docker-compose.yml -f docker-compose.build.yml up -d --build

FROM eclipse-temurin:21-jre-jammy

# Часовой пояс сервера приложения — Москва (журналы операций пишутся в этом поясе).
ENV TZ=Europe/Moscow \
    LANG=C.UTF-8 \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=60 -XX:+UseSerialGC -Xss512k"

RUN apt-get update \
 && apt-get install -y --no-install-recommends tzdata \
 && ln -snf /usr/share/zoneinfo/$TZ /etc/localtime \
 && echo "$TZ" > /etc/timezone \
 && rm -rf /var/lib/apt/lists/*

# Запуск не от root: создаём непривилегированного пользователя.
RUN groupadd --system --gid 1001 app \
 && useradd --system --uid 1001 --gid app --home-dir /app --shell /usr/sbin/nologin app

WORKDIR /app

# Имя jar в контексте сборки. Локально можно передать --build-arg JAR_FILE=target/warehouse-0.0.1-SNAPSHOT.jar
ARG JAR_FILE=warehouse.jar
COPY ${JAR_FILE} /app/app.jar

# Каталог под будущие загружаемые файлы (фото моделей и т. п.) — монтируется томом.
RUN mkdir -p /app/uploads /app/backup-control && chown -R app:app /app

USER app

EXPOSE 8080

# JVM берёт параметры памяти из JAVA_TOOL_OPTIONS (переопределяется в compose).
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
