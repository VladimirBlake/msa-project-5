package com.example.batchprocessing;

import javax.sql.DataSource;

import org.springframework.batch.core.configuration.annotation.StepScope;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.Step;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.item.database.BeanPropertyItemSqlParameterSourceProvider;
import org.springframework.batch.item.database.JdbcBatchItemWriter;
import org.springframework.batch.item.database.builder.JdbcBatchItemWriterBuilder;
import org.springframework.batch.item.file.FlatFileItemReader;
import org.springframework.batch.item.file.builder.FlatFileItemReaderBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;

@Configuration
public class BatchConfiguration {

    // ---- Readers (StepScope ensures fresh reader per job run) ----

    @Bean
    @StepScope
    public FlatFileItemReader<Loyality> loyalityReader() {
        return new FlatFileItemReaderBuilder<Loyality>()
                .name("loyalityItemReader")
                .resource(new ClassPathResource("loyality_data.csv"))
                .delimited()
                .names("productSku", "loyalityData")
                .fieldSetMapper(fieldSet -> new Loyality(
                        fieldSet.readLong("productSku"),
                        fieldSet.readString("loyalityData")))
                .build();
    }

    @Bean
    @StepScope
    public FlatFileItemReader<Product> productReader() {
        return new FlatFileItemReaderBuilder<Product>()
                .name("productItemReader")
                .resource(new ClassPathResource("product-data.csv"))
                .delimited()
                .names("productId", "productSku", "productName", "productAmount", "productData")
                .fieldSetMapper(fieldSet -> new Product(
                        fieldSet.readLong("productId"),
                        fieldSet.readLong("productSku"),
                        fieldSet.readString("productName"),
                        fieldSet.readLong("productAmount"),
                        fieldSet.readString("productData")))
                .build();
    }

    // ---- Writers ----

    @Bean
    public JdbcBatchItemWriter<Loyality> loyalityWriter(DataSource dataSource) {
        return new JdbcBatchItemWriterBuilder<Loyality>()
                .itemSqlParameterSourceProvider(new BeanPropertyItemSqlParameterSourceProvider<>())
                .sql("INSERT INTO loyality_data (product_sku, loyality_data) VALUES (:productSku, :loyalityData) "
                        + "ON CONFLICT (product_sku) DO UPDATE SET loyality_data = EXCLUDED.loyality_data")
                .dataSource(dataSource)
                .build();
    }

    @Bean
    public JdbcBatchItemWriter<EnrichedProduct> productWriter(DataSource dataSource) {
        return new JdbcBatchItemWriterBuilder<EnrichedProduct>()
                .sql("INSERT INTO products (product_id, product_sku, product_name, product_amount, product_data, loyality_data) "
                        + "VALUES (:productId, :productSku, :productName, :productAmount, :productData, :loyalityData)")
                .itemSqlParameterSourceProvider(new BeanPropertyItemSqlParameterSourceProvider<>())
                .dataSource(dataSource)
                .build();
    }

    // ---- Steps ----

    @Bean
    public Step loadLoyalityStep(JobRepository jobRepository,
                                  DataSourceTransactionManager transactionManager,
                                  FlatFileItemReader<Loyality> loyalityReader,
                                  JdbcBatchItemWriter<Loyality> loyalityWriter) {
        return new StepBuilder("loadLoyalityStep", jobRepository)
                .<Loyality, Loyality>chunk(1000, transactionManager)
                .reader(loyalityReader)
                .writer(loyalityWriter)
                .faultTolerant()
                .skipLimit(100)
                .skip(Exception.class)
                .retryLimit(3)
                .retry(Exception.class)
                .build();
    }

    @Bean
    public Step processProductsStep(JobRepository jobRepository,
                                     DataSourceTransactionManager transactionManager,
                                     FlatFileItemReader<Product> productReader,
                                     ProductItemProcessor processor,
                                     JdbcBatchItemWriter<EnrichedProduct> productWriter) {
        return new StepBuilder("processProductsStep", jobRepository)
                .<Product, EnrichedProduct>chunk(1000, transactionManager)
                .reader(productReader)
                .processor(processor)
                .writer(productWriter)
                .faultTolerant()
                .skipLimit(100)
                .skip(Exception.class)
                .retryLimit(3)
                .retry(Exception.class)
                .build();
    }

    // ---- Job ----

    @Bean
    public Job importProductJob(JobRepository jobRepository,
                                 JobCompletionNotificationListener listener,
                                 Step loadLoyalityStep,
                                 Step processProductsStep) {
        return new JobBuilder("importProductJob", jobRepository)
                .listener(listener)
                .start(loadLoyalityStep)
                .next(processProductsStep)
                .build();
    }
}
