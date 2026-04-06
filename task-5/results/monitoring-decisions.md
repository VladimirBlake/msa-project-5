# Обоснование выбора метрик, логирования и оповещений

**Автор: Владимир Рябцев**

**Дата: 06.04.2026**

---

## 1. Выбор метрик для мониторинга

### Способ экспорта: Spring Boot Actuator + Micrometer Prometheus Registry

**Обоснование:** Actuator встроен в Spring Boot и экспортирует метрики через endpoint `/actuator/prometheus` в формате, который Prometheus скрейпит напрямую (pull-модель). Это проще, чем JMX Exporter (требует отдельного агента) или Push Gateway (требует дополнительного компонента).

### Выбор методологии: USE (Utilization, Saturation, Errors)

В курсе рассматривались три подхода к выбору метрик мониторинга:
- **USE** (Utilization, Saturation, Errors) — ориентирован на **ресурсы** (CPU, память, пулы).
- **RED** (Rate, Errors, Duration) — ориентирован на **запросы** (HTTP-сервисы).
- **Четыре золотых сигнала** (Latency, Traffic, Errors, Saturation) — универсальный подход Google SRE.

Для batch-обработки (Spring Batch ETL) выбран метод **USE**, потому что:
- Это **не request-driven** сервис — нет пользовательских HTTP-запросов, поэтому Rate/Latency из RED неинформативны.
- Ключевые риски при 400K+ строк/сутки — **исчерпание ресурсов**: OOM по памяти, перегрузка CPU, исчерпание пула соединений к БД.
- USE позволяет по каждому ресурсу задать три вопроса: насколько загружен (U), есть ли очереди (S), есть ли ошибки (E).

### Ключевые метрики по модели USE

| Ресурс | USE-аспект | Метрика Prometheus | Зачем |
|---|---|---|---|
| **Приложение** | Errors | `up{job="batch-processing"}` | Обнаружение падения сервиса — ошибка на уровне всего процесса |
| **CPU** | Utilization | `process_cpu_usage` | Загрузка процессора при пиковой обработке (400K+ строк) |
| **JVM Heap** | Utilization | `jvm_memory_used_bytes{area="heap"}` | Степень использования памяти, предотвращение OOM |
| **JVM Heap** | Saturation | `jvm_memory_max_bytes{area="heap"}` | Потолок памяти — при приближении used к max → необходимость scale-up |
| **DB Connection Pool** | Utilization | `hikaricp_connections_active` | Сколько соединений из пула занято прямо сейчас |
| **DB Connection Pool** | Saturation | `hikaricp_connections_pending` | Запросы, ожидающие свободного соединения — признак исчерпания пула |

Метрики RED (Rate, Duration) для данного кейса не применяются, так как приложение не обрабатывает HTTP-трафик, а выполняет пакетную обработку по расписанию.

## 2. Выбор решения для логирования

### Стек: Filebeat → Logstash → Elasticsearch → Kibana (ELK)

**Обоснование:**
- **Filebeat** — легковесный shipper, собирает Docker stdout-логи без изменений в приложении. Не требует сетевого подключения от приложения к ELK.
- **Logstash** — позволяет трансформировать и маршрутизировать логи (в будущем фильтровать, обогащать).
- **Elasticsearch** — индексирует и хранит логи, обеспечивает полнотекстовый поиск.
- **Kibana** — UI для просмотра и анализа логов с возможностью визуализации.

### Формат логов: JSON (logstash-logback-encoder)

Приложение логирует в JSON через `LogstashEncoder` (logback-spring.xml). Это позволяет:
- Filebeat/Logstash парсят поля автоматически (без grok-паттернов).
- Каждая запись содержит структурированные поля: `timestamp`, `level`, `logger_name`, `message`, `application`.
- В Kibana можно фильтровать по любому полю.


## 3. Конфигурация оповещений

### Выбор: Prometheus Alerting Rules

**Обоснование:** Алерты в Prometheus — самый простой вариант для PoC. Правила описаны в `alerts.yml`, вычисляются на стороне Prometheus без дополнительных компонентов.

### Настроенные алерты

| Алерт | Условие | Severity | Зачем |
|---|---|---|---|
| `BatchProcessingDown` | `up == 0` более 30с | critical | Приложение упало — данные не обрабатываются |
| `HighHeapMemoryUsage` | Heap > 80% более 1 мин | warning | Предупреждение о приближении к OOM |

Для production-среды стоит добавить Alertmanager для маршрутизации уведомлений (email, Slack, PagerDuty).
