package com.example.batchprocessing;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.JobExecution;
import org.springframework.batch.core.JobExecutionListener;
import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class JobCompletionNotificationListener implements JobExecutionListener {

	private static final Logger log = LoggerFactory.getLogger(JobCompletionNotificationListener.class);
	private static final int VERIFICATION_SAMPLE_SIZE = 20;

	private final JdbcTemplate jdbcTemplate;

	public JobCompletionNotificationListener(JdbcTemplate jdbcTemplate) {
		this.jdbcTemplate = jdbcTemplate;
	}

	@Override
	public void afterJob(JobExecution jobExecution) {
		if (jobExecution.getStatus() == BatchStatus.COMPLETED) {
			Integer totalCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM products", Integer.class);
			log.info("!!! JOB FINISHED! Total products in database: {}", totalCount);

			log.info("--- Verification sample (first {} rows) ---", VERIFICATION_SAMPLE_SIZE);
			jdbcTemplate
				.query("SELECT productId, productSku, productName, productAmount, productData FROM products ORDER BY productId LIMIT " + VERIFICATION_SAMPLE_SIZE,
					new DataClassRowMapper<>(Product.class))
				.forEach(product -> log.info("Transformed <{}> in the database.", product));
		} else {
			log.error("!!! JOB FAILED with status: {}", jobExecution.getStatus());
			jobExecution.getAllFailureExceptions()
				.forEach(ex -> log.error("Job failure exception: ", ex));
		}
	}
}
