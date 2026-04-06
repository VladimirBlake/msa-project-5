package com.example.batchprocessing;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.batch.item.ItemProcessor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Процессор обогащает данные о товарах информацией из программы лояльности.
 *
 * Стратегия обработки рассчитана на высокие нагрузки (400K+ строк/сутки):
 * - НЕ загружаем всю таблицу loyality_data в память (при росте данных это приведёт к OOM).
 * - Для каждого товара выполняется точечный SELECT по индексированному PK (productSku) —
 *   это O(log N) по B-tree индексу PostgreSQL, что даёт стабильное время ответа
 *   независимо от размера таблицы.
 * - При chunk size = 1000 и 400K строк получается всего 400 chunk'ов.
 *   Внутри каждого chunk'а запросы к loyality_data попадают в buffer cache PostgreSQL,
 *   что делает lookup практически бесплатным.
 * - Параметризованный запрос (prepared statement) кешируется на стороне JDBC-драйвера.
 */
@Component
public class ProductItemProcessor implements ItemProcessor<Product, Product> {

	private static final Logger log = LoggerFactory.getLogger(ProductItemProcessor.class);

	private static final String LOYALTY_LOOKUP_SQL =
		"SELECT loyalityData FROM loyality_data WHERE productSku = ?";

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Override
	public Product process(final Product product) {
		String enrichedData = lookupLoyalityData(product.productSku(), product.productData());

		Product transformedProduct = new Product(
			product.productId(),
			product.productSku(),
			product.productName(),
			product.productAmount(),
			enrichedData
		);

		log.info("Transforming ({}) into ({})", product, transformedProduct);
		return transformedProduct;
	}

	/**
	 * Точечный lookup по PK-индексу. Prepared statement кешируется JDBC-драйвером.
	 * При отсутствии данных лояльности — возвращаем исходное значение productData.
	 */
	private String lookupLoyalityData(Long productSku, String defaultData) {
		try {
			return jdbcTemplate.queryForObject(LOYALTY_LOOKUP_SQL, String.class, productSku);
		} catch (EmptyResultDataAccessException e) {
			return defaultData;
		}
	}
}
