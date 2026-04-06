#!/usr/bin/env python3
"""
Скрипт экспорта данных из PostgreSQL в CSV-файлы.
Используется в K8s CronJob для ежедневной выгрузки данных
в специализированное хранилище для аналитиков.
"""

import csv
import logging
import os
import sys
from datetime import datetime

import psycopg2

logging.basicConfig(
    level=logging.INFO,
    format="%(asctime)s [%(levelname)s] %(message)s",
)
logger = logging.getLogger(__name__)

# ── Параметры подключения к БД (из переменных окружения) ──────────────
DB_HOST = os.getenv("DB_HOST", "postgres")
DB_PORT = os.getenv("DB_PORT", "5432")
DB_NAME = os.getenv("DB_NAME", "logistics")
DB_USER = os.getenv("DB_USER", "postgres")
DB_PASSWORD = os.getenv("DB_PASSWORD", "postgres")

# ── Таблицы для экспорта ──────────────────────────────────────────────
TABLES = os.getenv("EXPORT_TABLES", "shipments").split(",")

# ── Директория для сохранения CSV ─────────────────────────────────────
OUTPUT_DIR = os.getenv("OUTPUT_DIR", "/export-data")


def get_connection():
    """Установить соединение с PostgreSQL."""
    logger.info("Подключение к БД %s:%s/%s ...", DB_HOST, DB_PORT, DB_NAME)
    conn = psycopg2.connect(
        host=DB_HOST,
        port=DB_PORT,
        dbname=DB_NAME,
        user=DB_USER,
        password=DB_PASSWORD,
    )
    logger.info("Подключение установлено.")
    return conn


def export_table(conn, table_name: str, output_dir: str) -> str:
    """Экспортировать одну таблицу в CSV-файл, вернуть путь к файлу."""
    timestamp = datetime.utcnow().strftime("%Y%m%d_%H%M%S")
    filename = f"{table_name}_{timestamp}.csv"
    filepath = os.path.join(output_dir, filename)

    logger.info("Экспорт таблицы '%s' → %s ...", table_name, filepath)

    cur = conn.cursor()
    # Получаем названия колонок
    cur.execute(
        "SELECT column_name FROM information_schema.columns "
        "WHERE table_name = %s ORDER BY ordinal_position",
        (table_name,),
    )
    columns = [row[0] for row in cur.fetchall()]
    if not columns:
        raise ValueError(f"Таблица '{table_name}' не найдена или не имеет колонок")

    # Используем серверный курсор для потоковой выгрузки больших таблиц
    cur.execute(f"SELECT * FROM {table_name}")  # noqa: S608

    rows_exported = 0
    with open(filepath, "w", newline="", encoding="utf-8") as csvfile:
        writer = csv.writer(csvfile)
        writer.writerow(columns)
        while True:
            rows = cur.fetchmany(size=5000)
            if not rows:
                break
            writer.writerows(rows)
            rows_exported += len(rows)

    cur.close()
    logger.info(
        "Таблица '%s': экспортировано %d строк → %s",
        table_name,
        rows_exported,
        filepath,
    )
    return filepath


def main():
    os.makedirs(OUTPUT_DIR, exist_ok=True)

    conn = None
    try:
        conn = get_connection()

        exported_files = []
        for table in TABLES:
            table = table.strip()
            if not table:
                continue
            filepath = export_table(conn, table, OUTPUT_DIR)
            exported_files.append(filepath)

        logger.info("═══ Экспорт завершён успешно ═══")
        logger.info("Экспортированные файлы:")
        for f in exported_files:
            size_mb = os.path.getsize(f) / (1024 * 1024)
            logger.info("  • %s (%.2f MB)", f, size_mb)

    except Exception:
        logger.exception("Ошибка при экспорте данных")
        sys.exit(1)
    finally:
        if conn:
            conn.close()
            logger.info("Соединение с БД закрыто.")


if __name__ == "__main__":
    main()
