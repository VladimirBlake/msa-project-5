package com.example.batchprocessing;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Spring Batch ETL приложение с мониторингом и логированием.
 *
 * В отличие от standalone batch — НЕ вызываем System.exit(),
 * так как встроенный Tomcat должен оставаться запущенным
 * для экспорта Prometheus-метрик через /actuator/prometheus.
 */
@SpringBootApplication
public class BatchProcessingApplication {

	public static void main(String[] args) {
		SpringApplication.run(BatchProcessingApplication.class, args);
	}
}
