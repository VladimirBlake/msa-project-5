## Высокоуровневое описание решения
1. Kubernetes CronJob из коробки запускает задачу в 06:00.
2. Внутри pod запускается приложение, в котором Python или Go скрипт делает `SELECT ... JOIN ...` и пишет CSV
3. stdout логи пишутся в централизованное хранилище (например, Loki или ELK), а K8s метрики (завершился успешно/нет, время выполнения) собираются Prometheus
4. По завершении выполнения процедуры, pod удаляется

## Пример YAML конфигурации для CronJob
```yaml
apiVersion: batch/v1
kind: CronJob
metadata:
  name: b2b-price-export
spec:
  schedule: "0 6 * * *"
  jobTemplate:
    spec:
      template:
        spec:
          containers:
          - name: exporter
            image: myregistry/price-exporter:latest
            env:
            - name: DB_DSN
              valueFrom:
                secretKeyRef:
                  name: postgres-secret
                  key: dsn
            command: ["python", "/app/export.py"]
            resources:
              requests:
                memory: "256Mi"
                cpu: "100m"
              limits:
                memory: "512Mi"
                cpu: "500m"
          restartPolicy: OnFailure
```