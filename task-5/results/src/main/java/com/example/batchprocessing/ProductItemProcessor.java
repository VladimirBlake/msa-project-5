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
 * - НЕ загружаем всю таблицу loyality_data в память (при росте данных → OOM).
 * - Точечный SELECT по PK-индексу (productSku) — O(log N) по B-tree.
 * - Prepared statement кешируется JDBC-драйвером PostgreSQL.
 * - При chunk size = 1000 горячие данные остаются в buffer cache БД.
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

	private String lookupLoyalityData(Long productSku, String defaultData) {
		try {
			return jdbcTemplate.queryForObject(LOYALTY_LOOKUP_SQL, String.class, productSku);
		} catch (EmptyResultDataAccessException e) {
			return defaultData;
		}
	}
}
