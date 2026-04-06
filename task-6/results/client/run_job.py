"""
Client that triggers the Spring Batch ETL job via REST API.
Waits for the application to become healthy, then calls POST /api/jobs/import.
"""

import time
import sys
import requests

APP_BASE_URL = "http://app:8080"
HEALTH_URL = f"{APP_BASE_URL}/actuator/health"
JOB_URL = f"{APP_BASE_URL}/api/jobs/import"

MAX_RETRIES = 30
RETRY_DELAY = 2  # seconds


def wait_for_app():
    """Wait until the app health endpoint returns 200."""
    print(f"Waiting for application at {HEALTH_URL} ...")
    for attempt in range(1, MAX_RETRIES + 1):
        try:
            resp = requests.get(HEALTH_URL, timeout=5)
            if resp.status_code == 200:
                print(f"Application is ready (attempt {attempt})")
                return True
        except requests.ConnectionError:
            pass
        except requests.Timeout:
            pass
        print(f"  attempt {attempt}/{MAX_RETRIES} — not ready yet, retrying in {RETRY_DELAY}s")
        time.sleep(RETRY_DELAY)
    return False


def trigger_job():
    """POST to /api/jobs/import and print the response."""
    print(f"\nTriggering ETL job: POST {JOB_URL}")
    try:
        resp = requests.post(JOB_URL, timeout=120)
        print(f"HTTP {resp.status_code}")
        print(resp.json())
        return resp.status_code == 200
    except Exception as e:
        print(f"Error triggering job: {e}")
        return False


def main():
    if not wait_for_app():
        print("ERROR: application did not become ready in time")
        sys.exit(1)

    success = trigger_job()
    if success:
        print("\n✅ Job completed successfully!")
    else:
        print("\n❌ Job failed or returned an error")
        sys.exit(1)


if __name__ == "__main__":
    main()
