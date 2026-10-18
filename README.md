# Складской учёт оптических оправ

Веб-система для оптового поставщика оправ для очков (складской учёт, размещение по ячейкам, образцы в чемоданах, открытые заказы магазинов).

## Стек технологий
- Java 21
- Spring Boot 4.0.x
- Hibernate 7.x
- PostgreSQL 17
- Flyway
- Thymeleaf, Bootstrap 5 (локально в static/, без CDN)
- Spring Security

---

## Требования к окружению
- Установленная Java (JDK 21): убедитесь, что `JAVA_HOME` указывает на JDK 21.
- PostgreSQL 17, запущенный на порту 5432.
- Базы данных:
  - `warehouse` — рабочая база данных.
  - `warehouse_test` — база данных для прогона тестов.

Создание баз данных в PostgreSQL:
```bash
psql -h 127.0.0.1 -U postgres -c "CREATE DATABASE warehouse;"
psql -h 127.0.0.1 -U postgres -c "CREATE DATABASE warehouse_test;"
```

---

## Конфигурация и запуск

### Учётные данные для локальной разработки:
- **Логин:** `admin`
- **Пароль:** `admin`
*(Также доступны: `manager` / `manager`, `warehouse` / `warehouse`, `rep` / `rep`).

> **Внимание:** В боевой среде пароли и подключение к БД задаются через переменные окружения:
> - `SPRING_DATASOURCE_URL`
> - `SPRING_DATASOURCE_USERNAME`
> - `SPRING_DATASOURCE_PASSWORD`
> - `APP_ADMIN_PASSWORD`

### Команды Maven Wrapper (`./mvnw`):

#### 1. Сборка проекта
```bash
./mvnw clean compile
```

#### 2. Запуск автотестов
```bash
./mvnw test
```

#### 3. Запуск приложения
```bash
./mvnw spring-boot:run
```
После старта приложение доступно по адресу: [http://localhost:8080](http://localhost:8080).
