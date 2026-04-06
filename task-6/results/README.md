# Задание 6 — API запуска ETL-задачи с трейсингом

## Выбор технологии трейсинга: OpenTelemetry

Для реализации распределённого трейсинга был выбран **OpenTelemetry** (через Micrometer Tracing Bridge) вместо альтернатив (Brave/Zipkin, Jaeger напрямую).

### Причины выбора

1. **Vendor-neutral стандарт** — OpenTelemetry является индустриальным стандартом (CNCF), не привязан к конкретному бэкенду. Логи с `traceId`/`spanId` можно отправить в любую систему: ELK, Jaeger, Zipkin, Datadog, Grafana Tempo.

2. **Нативная поддержка в Spring Boot 3** — Spring Boot 3.x использует Micrometer Tracing как единый фасад. Мост `micrometer-tracing-bridge-otel` подключается одной зависимостью без дополнительной конфигурации.

3. **Автоматическая propagation** — traceId и spanId автоматически прокидываются через MDC (Mapped Diagnostic Context) в логи. Не нужен ручной код для передачи контекста между компонентами.

4. **Единый traceId на весь запрос** — все логи одного HTTP-вызова `POST /api/jobs/import` (controller → batch job → steps → listener) объединяются общим traceId, а отдельные этапы (loadLoyality, processProducts) получают свои spanId.

### Реализация

- `micrometer-tracing-bridge-otel` + `opentelemetry-exporter-otlp` в `build.gradle`
- `management.tracing.sampling.probability=1.0` — 100% сэмплирование
- `LogstashEncoder` в logback автоматически включает `traceId`/`spanId` из MDC в JSON-логи
- Filebeat → Logstash → Elasticsearch — трейсы доступны в Kibana для поиска и фильтрации
