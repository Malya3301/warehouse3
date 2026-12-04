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

# В образ Temurin уже входит tzdata.
RUN test -r "/usr/share/zoneinfo/$TZ" \
 && ln -snf "/usr/share/zoneinfo/$TZ" /etc/localtime \
 && echo "$TZ" > /etc/timezone

# Запуск не от root: создаём непривилегированного пользователя.
RUN groupadd --system --gid 1001 app \
 && useradd --system --uid 1001 --gid app --home-dir /app --shell /usr/sbin/nologin app

WORKDIR /app

# Имя готового jar в корне контекста сборки.
ARG JAR_FILE=warehouse.jar
COPY --chown=app:app ${JAR_FILE} /app/app.jar

# Каталог под будущие загружаемые файлы (фото моделей и т. п.) — монтируется томом.
RUN install -d -o app -g app /app/uploads /app/backup-control

USER app

EXPOSE 8080

# JVM берёт параметры памяти из JAVA_TOOL_OPTIONS (переопределяется в compose).
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
