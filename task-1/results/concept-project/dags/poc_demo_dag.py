from airflow import DAG
from airflow.operators.python import PythonOperator, BranchPythonOperator
from airflow.operators.email import EmailOperator
from airflow.operators.dummy import DummyOperator
from datetime import datetime, timedelta
import pandas as pd
import os
import logging

# Настройка логирования
logger = logging.getLogger(__name__)

# 📌 1. Retry-политика (3 попытки, задержка 2 минуты)
default_args = {
    'owner': 'poc_demo',
    'depends_on_past': False,
    'start_date': datetime(2024, 1, 1),
    'email_on_failure': True,           # 📧 Email при ошибке
    'email_on_retry': True,              # 📧 Email при повторной попытке
    'email': ['poc-team@example.com'],   # Кому отправлять
    'retries': 3,                        # 🔄 Количество повторных попыток
    'retry_delay': timedelta(minutes=2), # ⏱️ Задержка между попытками
    'retry_exponential_backoff': True,   # 📈 Экспоненциальная задержка
}

# Создание DAG
dag = DAG(
    'poc_demo_pipeline',
    default_args=default_args,
    description='POC демо: чтение CSV, ветвление, email, retry',
    schedule_interval='@once',  # Запустится один раз (для демо)
    catchup=False,
    tags=['poc', 'demo'],
)

# 📂 2. Чтение данных из CSV
def read_csv_file(**context):
    """Чтение CSV файла с заказами"""
    file_path = '/opt/airflow/data/orders.csv'
    
    if not os.path.exists(file_path):
        raise FileNotFoundError(f"Файл {file_path} не найден!")
    
    df = pd.read_csv(file_path)
    
    # Сохраняем данные в XCom (для демонстрации)
    total_amount = df['amount'].sum()
    avg_amount = df['amount'].mean()
    
    context['ti'].xcom_push(key='total_amount', value=total_amount)
    context['ti'].xcom_push(key='avg_amount', value=avg_amount)
    context['ti'].xcom_push(key='row_count', value=len(df))
    
    logger.info(f"✅ Прочитано {len(df)} заказов")
    logger.info(f"💰 Общая сумма: {total_amount}")
    logger.info(f"📊 Средний чек: {avg_amount}")
    
    return f"Успешно обработано {len(df)} строк"

read_task = PythonOperator(
    task_id='read_csv_data',
    python_callable=read_csv_file,
    provide_context=True,
    dag=dag,
)

# 📊 3. Анализ данных (проверка условия для ветвления)
def analyze_and_branch(**context):
    """Анализирует данные и решает, какой путь выбрать"""
    total_amount = context['ti'].xcom_pull(key='total_amount', task_ids='read_csv_data')
    avg_amount = context['ti'].xcom_pull(key='avg_amount', task_ids='read_csv_data')
    
    # Условие для ветвления: если средний чек > 2000, идем в VIP-обработку
    if avg_amount > 2000:
        logger.info(f"🚀 Средний чек {avg_amount} > 2000 → Высокий приоритет")
        return 'high_value_processing'
    else:
        logger.info(f"📉 Средний чек {avg_amount} <= 2000 → Обычная обработка")
        return 'normal_processing'

branch_task = BranchPythonOperator(
    task_id='analyze_and_branch',
    python_callable=analyze_and_branch,
    provide_context=True,
    dag=dag,
)

# 💎 4. Ветка 1: Обработка высоких значений (с retry)
def high_value_process(**context):
    """Имитация обработки VIP-заказов"""
    total_amount = context['ti'].xcom_pull(key='total_amount', task_ids='read_csv_data')
    
    # Имитируем сложную обработку (может упасть)
    logger.info(f"✨ Обработка VIP заказов на сумму {total_amount}")
    
    # Демонстрация retry: рандомная ошибка (для теста)
    import random
    if random.random() < 0.3:  # 30% шанс ошибки для демонстрации retry
        raise Exception("⚠️ Временная ошибка соединения с платежной системой")
    
    return f"VIP обработка завершена. Сумма: {total_amount}"

high_task = PythonOperator(
    task_id='high_value_processing',
    python_callable=high_value_process,
    provide_context=True,
    retries=2,  # Переопределяем retry для этой задачи
    retry_delay=timedelta(minutes=1),
    dag=dag,
)

# 📦 5. Ветка 2: Обычная обработка
def normal_process(**context):
    """Имитация обычной обработки"""
    row_count = context['ti'].xcom_pull(key='row_count', task_ids='read_csv_data')
    logger.info(f"📦 Обычная обработка {row_count} заказов")
    return f"Обычная обработка {row_count} заказов завершена"

normal_task = PythonOperator(
    task_id='normal_processing',
    python_callable=normal_process,
    provide_context=True,
    dag=dag,
)

# 📧 6. Email уведомление об успешном завершении
success_email = EmailOperator(
    task_id='send_success_email',
    to=['poc-team@example.com'],
    subject='✅ Airflow POC: Pipeline успешно завершен',
    html_content="""
    <h2>Pipeline выполнен успешно!</h2>
    <p>Все задачи отработали без ошибок.</p>
    <h3>Детали выполнения:</h3>
    <ul>
        <li>Время запуска: {{ ds }}</li>
        <li>Даг: {{ dag.dag_id }}</li>
        <li>Статус: УСПЕХ</li>
    </ul>
    <p>Скриншоты POC демонстрируют:<br/>
    - Чтение из CSV<br/>
    - Ветвление на основе анализа данных<br/>
    - Retry политику (3 попытки)<br/>
    - Email уведомления</p>
    """,
    dag=dag,
)

# 📧 7. Email при неудаче (уже настроен в default_args)
# Дополнительно создаем Dummy для объединения веток
join = DummyOperator(
    task_id='join_branches',
    trigger_rule='one_success',  # Ждем успеха хотя бы одной ветки
    dag=dag,
)

# 🔗 Настройка зависимостей
read_task >> branch_task
branch_task >> high_task >> join
branch_task >> normal_task >> join
join >> success_email