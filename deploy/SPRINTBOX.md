# Развёртывание «Складского учёта» на Sprintbox

Для первого показа подойдёт бокс с Ubuntu 24.04 LTS (x86-64), 2 vCPU, 2 ГБ RAM и диском от 25 ГБ. PostgreSQL, приложение, Caddy и сервис резервных копий запускаются через Docker Compose.

## 1. Создать бокс

В личном кабинете Sprintbox создайте бокс с указанной конфигурацией. Назначьте публичный IPv4 и добавьте свой публичный SSH-ключ при создании. В терминале Windows PowerShell, macOS или Linux ключ при необходимости создаётся командой `ssh-keygen -t ed25519`. В панель добавляется файл `id_ed25519.pub`. Логин SSH и IP возьмите из карточки созданного бокса.

В сетевых правилах бокса разрешите SSH (TCP 22, по возможности для своего IP), HTTP и HTTPS (TCP 80 и 443). PostgreSQL работает внутри сети Docker. Для сайта публично нужны только 80 и 443.

В зоне DNS создайте запись типа A для поддомена склада, например `warehouse.example.ru`, на публичный IPv4 бокса. Если для этого поддомена уже есть запись AAAA, она должна указывать на настроенный IPv6 бокса либо её нужно убрать. Управляйте записями в той панели, где обслуживается DNS домена.

На своём компьютере подключитесь к боксу, подставив логин и адрес из панели:

```bash
ssh USER@SERVER_IP
```

## 2. Установить Docker

На сервере Ubuntu:

```bash
sudo apt update
sudo apt install -y ca-certificates curl unzip openssl
sudo install -m 0755 -d /etc/apt/keyrings
sudo curl -fsSL https://download.docker.com/linux/ubuntu/gpg -o /etc/apt/keyrings/docker.asc
sudo chmod a+r /etc/apt/keyrings/docker.asc
echo "deb [arch=$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/docker.asc] https://download.docker.com/linux/ubuntu $(. /etc/os-release && echo "$VERSION_CODENAME") stable" | sudo tee /etc/apt/sources.list.d/docker.list >/dev/null
sudo apt update
sudo apt install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
sudo systemctl enable --now docker
sudo docker version
sudo docker compose version
```

Пошаговая документация по установке Docker доступна на сайте Docker. [Install Docker Engine on Ubuntu](https://docs.docker.com/engine/install/ubuntu/)

## 3. Загрузить программу

Скачайте на свой компьютер архивы `warehouse-server-config.zip` и `warehouse-images-linux-amd64.tar.gz`. Для переноса существующих данных скачайте отдельно `BACK1611_2000-verified-v22.dump` или возьмите актуальную копию из админки. В локальном терминале из каталога, где лежат файлы:

```bash
scp warehouse-server-config.zip warehouse-images-linux-amd64.tar.gz USER@SERVER_IP:
# Только для переноса данных
scp BACK1611_2000-verified-v22.dump USER@SERVER_IP:
```

На сервере:

```bash
sudo install -m 0750 -d /opt/warehouse
sudo unzip -n ~/warehouse-server-config.zip -d /opt/warehouse
sudo docker load -i ~/warehouse-images-linux-amd64.tar.gz
cd /opt/warehouse
sudo cp -n .env.example .env
sudo chmod 600 .env
openssl rand -hex 24
openssl rand -hex 24
sudo nano .env
```

Задайте `POSTGRES_PASSWORD` и `APP_ADMIN_PASSWORD` двумя разными сгенерированными значениями. Оставьте `POSTGRES_DB=warehouse` и `POSTGRES_USER=warehouse`. Поле `APP_IMAGE` в архиве конфигурации уже содержит тег проверенного образа. В `WAREHOUSE_DOMAIN` впишите свой поддомен без `https://`. Для автоматических копий оставьте `BACKUP_TIME=03:30` и `TZ=Europe/Moscow` или настройте своё время. Для новой базы вход будет под логином `admin`.

```bash
sudo docker compose -f docker-compose.yml -f docker-compose.public.yml config --quiet
```

## 4. Первый запуск с существующими данными

Эти команды рассчитаны на новый бокс и пустую БД. Если вы хотите начать с нуля, переходите к шагу 5. Если на этом боксе уже вносили данные, используйте шаг 7, чтобы восстановить копию в отдельную базу.

Начните только с PostgreSQL. В примере используются имя базы и пользователь `warehouse` из предыдущего шага.

```bash
cd /opt/warehouse
sudo docker compose up -d --wait db
chmod 600 ~/BACK1611_2000-verified-v22.dump
sudo docker compose exec -T db pg_restore --list < ~/BACK1611_2000-verified-v22.dump
sudo docker compose exec -T db pg_restore -U warehouse -d warehouse \
  --single-transaction --exit-on-error --no-owner --no-acl \
  < ~/BACK1611_2000-verified-v22.dump
sudo docker compose up -d app
sudo docker compose logs --tail=100 app
```

Дождитесь сообщения `Started WarehouseApplication`. Flyway обновит схему при запуске. Роли, логины и пароли пользователей переходят из дампа. `APP_ADMIN_PASSWORD` используется только для первоначального создания пользователя в базе без аккаунтов.

Перед открытием сайта извне смените пароли тестовых аккаунтов и отключите лишние аккаунты. На своём компьютере откройте отдельное SSH-подключение:

```bash
ssh -N -L 18080:127.0.0.1:8080 USER@SERVER_IP
```

Оставьте терминал открытым. В браузере откройте `http://localhost:18080`, войдите под администратором из перенесённой базы и откройте **«Администратор» → «Пользователи»**. Если изменили порт приложения в `.env`, используйте его вместо правого `8080` в SSH-команде. После смены пароля войдите заново через туннель и проверьте доступ.

## 5. Включить HTTPS

Убедитесь, что DNS уже указывает на бокс. На сервере:

```bash
cd /opt/warehouse
sudo docker compose -f docker-compose.yml -f docker-compose.public.yml up -d --pull never
sudo docker compose -f docker-compose.yml -f docker-compose.public.yml ps
sudo docker compose -f docker-compose.yml -f docker-compose.public.yml logs --tail=80 app https backup
```

Caddy получит сертификат, когда домен разрешается на этот бокс и доступны порты 80 и 443. Откройте `https://ВАШ_ПОДДОМЕН`. Войдите, проверьте остатки, витрину, чемоданы и вкладку «Резервные копии». Камера сканера на телефоне работает через HTTPS после выдачи разрешения в браузере.

## 6. Скачать копию на компьютер

Войдите администратором. Откройте **«Резервные копии» → «Создать резервную копию»**, дождитесь появления нового времени и нажмите **«Скачать последнюю копию»**. Браузер сохранит файл `.dump`. Этой же кнопкой можно скачать последний успешно завершённый автоматический бэкап. На сервере копии лежат в `/opt/warehouse/backups/automatic`. В архиве базы есть данные пользователей, поэтому храните копию в каталоге с ограниченным доступом.

## 7. Восстановить копию после начала работы

Сначала скачайте свежий бэкап текущей базы. Загрузите копию для восстановления на сервер через `scp`, например под именем `restore.dump`. Команды ниже восстанавливают её в отдельную базу и оставляют прежнюю доступной для быстрого отката.

Для файла, скачанного из админки, и проверенного файла `BACK1611_2000-verified-v22.dump` подходит `pg_restore` из этого контейнера. Если вы переносите более свежую базу, сделайте экспорт в формате Custom и используйте совместимую версию PostgreSQL. Исходный `BACK1611_2000.backup` можно заменить уже проверенной копией V22 из этого чата.

```bash
cd /opt/warehouse
chmod 600 ~/restore.dump
sudo docker compose exec -T db createdb -U warehouse warehouse_restored
sudo docker compose exec -T db pg_restore -U warehouse -d warehouse_restored \
  --single-transaction --exit-on-error --no-owner --no-acl < ~/restore.dump
sudo docker compose exec -T db psql -U warehouse -d warehouse_restored -c 'SELECT count(*) FROM stock;'
```

Выберите время, когда никто не работает в системе. Выполните `sudo docker compose stop app backup`. Сохраните копию `.env` с правами 600 и замените в основном файле `POSTGRES_DB=warehouse` на `POSTGRES_DB=warehouse_restored`. Повторите команду запуска из шага 5. Проверьте вход, остатки и журнал. Для отката верните прежнее имя базы в `.env` и повторите запуск. Движения, внесённые после переключения, останутся в той базе, в которой их провели.

## 8. Обновить программу

Перед обновлением скачайте свежий бэкап. Загрузите архив новых образов через `docker load`, обновите поставляемые файлы Compose и `deploy/backup-worker.sh`, сохраните свою `.env` и замените в ней `APP_IMAGE` на новый тег. Затем запустите команду из шага 5. Хранилище PostgreSQL находится в постоянном томе Compose. Для обновлений используйте тот же каталог и имя проекта Compose и избегайте команды `docker compose down -v`, которая удаляет тома.
