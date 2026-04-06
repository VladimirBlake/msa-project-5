package com.example.batchprocessing;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.JobExecution;
import org.springframework.batch.core.JobExecutionListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class JobCompletionNotificationListener implements JobExecutionListener {

    private static final Logger log = LoggerFactory.getLogger(JobCompletionNotificationListener.class);

    private final JdbcTemplate jdbcTemplate;

    public JobCompletionNotificationListener(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void afterJob(JobExecution jobExecution) {
        if (jobExecution.getStatus() == BatchStatus.COMPLETED) {
            log.info("!!! JOB FINISHED !!!");

            Long count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM products", Long.class);
            log.info("Total products in database: {}", count);

            jdbcTemplate
                    .query("SELECT product_id, product_sku, product_name, product_amount, product_data, loyality_data FROM products LIMIT 20",
                            (rs, row) -> String.format("id=%d sku=%d name=%-30s amount=%d data=%s loyalty=%s",
                                    rs.getLong(1), rs.getLong(2), rs.getString(3),
                                    rs.getLong(4), rs.getString(5), rs.getString(6)))
                    .forEach(r -> log.info("  => {}", r));
        } else {
            log.warn("Job finished with status: {}", jobExecution.getStatus());
        }
    }
}
