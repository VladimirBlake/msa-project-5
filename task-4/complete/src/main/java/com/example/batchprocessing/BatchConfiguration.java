package com.example.batchprocessing;

import javax.sql.DataSource;

import org.springframework.batch.core.Job;
import org.springframework.batch.core.Step;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.item.database.JdbcBatchItemWriter;
import org.springframework.batch.item.database.builder.JdbcBatchItemWriterBuilder;
import org.springframework.batch.item.file.FlatFileItemReader;
import org.springframework.batch.item.file.builder.FlatFileItemReaderBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;

/**
 * Конфигурация Spring Batch ETL-пайплайна.
 *
 * Архитектура рассчитана на обработку 400 000+ строк/сутки с растущей нагрузкой:
 *
 * 1. Chunk-oriented processing — данные обрабатываются пакетами (chunk),
 *    а не целиком в памяти. Chunk size = 1000 обеспечивает баланс между
 *    количеством транзакций и потреблением памяти.
 *
 * 2. Двухшаговый пайплайн:
 *    - loadLoyalityStep:    CSV → loyality_data (справочник, batch INSERT)
 *    - processProductsStep: CSV → обогащение из loyality_data → products
 *
 * 3. Fault tolerance (faultTolerant):
 *    - skipLimit — позволяет продолжить обработку при битых строках в CSV
 *    - retryLimit — автоматический retry при transient-ошибках БД
 *
 * 4. Масштабирование: при необходимости шаги можно распараллелить через
 *    TaskExecutor (multi-threaded step) или partitioning без изменения
 *    бизнес-логики Reader/Processor/Writer.
 */
@Configuration
public class BatchConfiguration {

	/** Размер chunk'а — количество записей в одной транзакции.
	 *  1000 строк × ~200 байт ≈ 200 КБ на chunk — минимальное потребление памяти.
	 *  При 400K строк это 400 транзакций, каждая коммитится отдельно. */
	private static final int CHUNK_SIZE = 1000;

	/** Допустимое количество пропущенных (битых) строк в CSV */
	private static final int SKIP_LIMIT = 100;

	/** Количество повторных попыток при transient-ошибках БД */
	private static final int RETRY_LIMIT = 3;

	// ======================== Step 0: Загрузка loyality_data.csv в БД ========================

	@Bean
	public FlatFileItemReader<Loyality> loyalityReader() {
		return new FlatFileItemReaderBuilder<Loyality>()
			.name("loyalityItemReader")
			.resource(new ClassPathResource("loyality_data.csv"))
			.delimited()
			.names("productSku", "loyalityData")
			.targetType(Loyality.class)
			.build();
	}

	@Bean
	public JdbcBatchItemWriter<Loyality> loyalityWriter(DataSource dataSource) {
		return new JdbcBatchItemWriterBuilder<Loyality>()
			.sql("INSERT INTO loyality_data (productSku, loyalityData) VALUES (:productSku, :loyalityData)")
			.dataSource(dataSource)
			.beanMapped()
			.build();
	}

	@Bean
	public Step loadLoyalityStep(JobRepository jobRepository, DataSourceTransactionManager transactionManager,
								 FlatFileItemReader<Loyality> loyalityReader, JdbcBatchItemWriter<Loyality> loyalityWriter) {
		return new StepBuilder("loadLoyalityStep", jobRepository)
			.<Loyality, Loyality>chunk(CHUNK_SIZE, transactionManager)
			.reader(loyalityReader)
			.writer(loyalityWriter)
			.faultTolerant()
			.skipLimit(SKIP_LIMIT)
			.skip(Exception.class)
			.retryLimit(RETRY_LIMIT)
			.retry(Exception.class)
			.build();
	}

	// ======================== Step 1: ETL продуктов с обогащением ========================

	@Bean
	public FlatFileItemReader<Product> reader() {
		return new FlatFileItemReaderBuilder<Product>()
			.name("productItemReader")
			.resource(new ClassPathResource("product-data.csv"))
			.delimited()
			.names("productId", "productSku", "productName", "productAmount", "productData")
			.targetType(Product.class)
			.build();
	}

	@Bean
	public ProductItemProcessor processor() {
		return new ProductItemProcessor();
	}

	@Bean
	public JdbcBatchItemWriter<Product> writer(DataSource dataSource) {
		return new JdbcBatchItemWriterBuilder<Product>()
			.sql("INSERT INTO products (productId, productSku, productName, productAmount, productData) " +
					"VALUES (:productId, :productSku, :productName, :productAmount, :productData)")
			.dataSource(dataSource)
			.beanMapped()
			.build();
	}

	@Bean
	public Step processProductsStep(JobRepository jobRepository, DataSourceTransactionManager transactionManager,
									FlatFileItemReader<Product> reader, ProductItemProcessor processor, JdbcBatchItemWriter<Product> writer) {
		return new StepBuilder("processProductsStep", jobRepository)
			.<Product, Product>chunk(CHUNK_SIZE, transactionManager)
			.reader(reader)
			.processor(processor)
			.writer(writer)
			.faultTolerant()
			.skipLimit(SKIP_LIMIT)
			.skip(Exception.class)
			.retryLimit(RETRY_LIMIT)
			.retry(Exception.class)
			.build();
	}

	// ======================== Job: последовательный запуск шагов ========================

	@Bean
	public Job importProductJob(JobRepository jobRepository,
								Step loadLoyalityStep,
								Step processProductsStep,
								JobCompletionNotificationListener listener) {
		return new JobBuilder("importProductJob", jobRepository)
			.listener(listener)
			.start(loadLoyalityStep)      // Шаг 0: загрузить данные лояльности в БД (chunk-based)
			.next(processProductsStep)     // Шаг 1: ETL продуктов с обогащением из loyality_data
			.build();
	}
}
