package com.example.batchprocessing;

import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.JobExecution;
import org.springframework.batch.core.JobParameters;
import org.springframework.batch.core.JobParametersBuilder;
import org.springframework.batch.core.launch.JobLauncher;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/jobs")
public class JobLaunchController {

    private static final Logger log = LoggerFactory.getLogger(JobLaunchController.class);

    private final JobLauncher jobLauncher;
    private final Job importProductJob;
    private final JdbcTemplate jdbcTemplate;

    public JobLaunchController(JobLauncher jobLauncher, Job importProductJob, JdbcTemplate jdbcTemplate) {
        this.jobLauncher = jobLauncher;
        this.importProductJob = importProductJob;
        this.jdbcTemplate = jdbcTemplate;
    }

    @PostMapping("/import")
    public ResponseEntity<Map<String, Object>> runImportJob() {
        try {
            // Clean previous data so the job can be re-run
            jdbcTemplate.execute("TRUNCATE TABLE products");
            jdbcTemplate.execute("TRUNCATE TABLE loyality_data");

            // Unique timestamp parameter allows re-launching the same job
            JobParameters params = new JobParametersBuilder()
                    .addLong("run.id", System.currentTimeMillis())
                    .toJobParameters();

            log.info("Launching importProductJob via REST API, run.id={}", params.getLong("run.id"));

            JobExecution execution = jobLauncher.run(importProductJob, params);

            log.info("Job finished with status: {}", execution.getStatus());

            return ResponseEntity.ok(Map.of(
                    "status", execution.getStatus().toString(),
                    "jobId", execution.getJobId(),
                    "startTime", execution.getStartTime() != null ? execution.getStartTime().toString() : "",
                    "endTime", execution.getEndTime() != null ? execution.getEndTime().toString() : ""
            ));
        } catch (Exception e) {
            log.error("Failed to launch job", e);
            return ResponseEntity.internalServerError().body(Map.of(
                    "status", "FAILED",
                    "error", e.getMessage()
            ));
        }
    }
}
