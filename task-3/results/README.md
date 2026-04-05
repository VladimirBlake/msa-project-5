# Задание 3 — K8s CronJob: ежедневный экспорт данных из БД

## Описание задачи

Онлайн-платформа грузоперевозок ежедневно в **20:00 МСК** выгружает данные из PostgreSQL в CSV-файлы для аналитического хранилища. Реализация — **Kubernetes CronJob**.

Экспортируемые таблицы:

| Таблица           | Описание              | Объём/день             |
|-------------------|-----------------------|------------------------|
| `shipments`       | Перевозки             | 50 000 – 200 000 строк |
| `shipment_events` | События по перевозкам | 500 000 – 1 000 000    |
| `drivers`         | Водители              | 1 000 – 5 000          |
| `vehicles`        | Транспорт             | 500 – 2 000            |
| `clients`         | Заказчики             | 10 000 – 50 000        |

---

## Структура проекта

```
task-3/results/
├── README.md                          # Этот файл
├── db/
│   └── init.sql                       # SQL: схема + тестовые данные
├── export-app/
│   ├── Dockerfile                     # Docker-образ приложения экспорта
│   ├── requirements.txt               # Python-зависимости
│   └── export.py                      # Скрипт экспорта таблицы → CSV
└── k8s/
    ├── secret.yaml                    # Secret: учётные данные БД
    ├── configmap.yaml                 # ConfigMap: список таблиц, путь выгрузки
    ├── postgres-init-configmap.yaml   # ConfigMap: SQL-инициализация PostgreSQL
    ├── postgres.yaml                  # Deployment + Service: PostgreSQL (для демо)
    ├── pvc.yaml                       # PersistentVolumeClaim: хранение CSV
    ├── cronjob.yaml                   # CronJob: ежедневный экспорт в 20:00
    └── job-manual.yaml                # Job: ручной одноразовый запуск (тестирование)
```

---

## Описание компонентов

### 1. Скрипт экспорта (`export-app/export.py`)

- Подключается к PostgreSQL (параметры — через env-переменные).
- Перебирает список таблиц из `EXPORT_TABLES`.
- Каждую таблицу выгружает в CSV через потоковое чтение (`fetchmany`) — подходит для больших объёмов.
- Файлы сохраняются в `/export-data` с именем вида `shipments_20260405_200015.csv`.

### 2. Docker-образ (`export-app/Dockerfile`)

- Базовый образ: `python:3.12-slim`.
- Устанавливает `psycopg2-binary`, копирует скрипт.
- Точка входа: `python export.py`.

### 3. K8s CronJob (`k8s/cronjob.yaml`)

- **Расписание:** `0 20 * * *` + `timeZone: Europe/Moscow` (20:00 по московскому времени).
- **concurrencyPolicy: Forbid** — не запускать новый Job, пока предыдущий не завершён.
- **backoffLimit: 2** — до 2 повторных попыток при ошибке.
- **activeDeadlineSeconds: 3600** — таймаут 1 час.
- Переменные окружения берутся из Secret и ConfigMap.
- CSV-файлы сохраняются на PersistentVolume.

### 4. Вспомогательные ресурсы

| Файл                            | Ресурс              | Назначение                              |
|---------------------------------|----------------------|-----------------------------------------|
| `secret.yaml`                   | Secret               | DB_HOST, DB_PORT, DB_NAME, DB_USER, DB_PASSWORD |
| `configmap.yaml`                | ConfigMap            | EXPORT_TABLES, OUTPUT_DIR               |
| `postgres-init-configmap.yaml`  | ConfigMap            | SQL-схема + тестовые данные             |
| `postgres.yaml`                 | Deployment + Service | PostgreSQL для демонстрации в Minikube  |
| `pvc.yaml`                      | PVC (5 Gi)           | Хранение экспортированных CSV           |

---

## Инструкция по запуску в Minikube

### Предварительные требования

- [Minikube](https://minikube.sigs.k8s.io/docs/start/) установлен
- [kubectl](https://kubernetes.io/docs/tasks/tools/) установлен
- Docker установлен

### Шаг 1. Запуск Minikube

```bash
minikube start --driver=docker
```

### Шаг 2. Сборка Docker-образа внутри Minikube

```bash
# Переключаем Docker-контекст на Minikube
eval $(minikube docker-env)

# Собираем образ
cd task-3/results/export-app
docker build -t db-export:latest .
```

### Шаг 3. Применение K8s-ресурсов

```bash
cd ../k8s

# 1. Secret и ConfigMap
kubectl apply -f secret.yaml
kubectl apply -f configmap.yaml
kubectl apply -f postgres-init-configmap.yaml

# 2. PVC для хранения CSV
kubectl apply -f pvc.yaml

# 3. PostgreSQL (для демонстрации)
kubectl apply -f postgres.yaml

# 4. Дождаться готовности PostgreSQL
kubectl wait --for=condition=ready pod -l app=postgres --timeout=120s

# 5. CronJob
kubectl apply -f cronjob.yaml
```

### Шаг 4. Ручной тестовый запуск

Не нужно ждать 20:00 — можно запустить Job вручную:

```bash
# Вариант 1: через отдельный манифест
kubectl apply -f job-manual.yaml

# Вариант 2: создать Job из CronJob
kubectl create job db-export-test --from=cronjob/db-export-cronjob
```

### Шаг 5. Проверка результатов

```bash
# Посмотреть статус Job
kubectl get jobs
kubectl get pods -l app=db-export

# Посмотреть логи экспорта
kubectl logs job/db-export-manual     # или job/db-export-test
```

### Шаг 6. Проверка CSV-файлов

Pod Job-а завершается после экспорта, поэтому `kubectl exec` в него не сработает.
CSV лежат на PVC — запускаем временный pod для просмотра:

```bash
# Запустить временный pod с доступом к PVC
kubectl run pvc-inspector --rm -it \
  --image=busybox \
  --overrides='{
    "spec": {
      "containers": [{
        "name": "pvc-inspector",
        "image": "busybox",
        "command": ["sh"],
        "stdin": true,
        "tty": true,
        "volumeMounts": [{
          "name": "data",
          "mountPath": "/export-data"
        }]
      }],
      "volumes": [{
        "name": "data",
        "persistentVolumeClaim": {
          "claimName": "export-data-pvc"
        }
      }]
    }
  }'

# Внутри пода:
ls -lh /export-data/          # список файлов
head -20 /export-data/shipments_*.csv   # первые 20 строк
wc -l /export-data/*.csv      # количество строк в каждом файле
cat /export-data/drivers_*.csv # полное содержимое небольшой таблицы
exit                           # pod автоматически удалится (--rm)
```

Альтернативный способ — скопировать файлы на локальную машину через ещё работающий pod Job-а (пока он не завершился) или через тот же временный pod:

```bash
# Пока временный pod запущен (в другом терминале):
kubectl cp pvc-inspector:/export-data ./exported-csv
```

### Шаг 6. Проверка CronJob

```bash
# Статус CronJob
kubectl get cronjob db-export-cronjob

# Ожидаемый вывод:
# NAME                 SCHEDULE      SUSPEND   ACTIVE   LAST SCHEDULE   AGE
# db-export-cronjob    0 20 * * *    False     0        <none>          5m
```
