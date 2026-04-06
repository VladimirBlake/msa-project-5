package com.example.batchprocessing;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.batch.item.ItemProcessor;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class ProductItemProcessor implements ItemProcessor<Product, EnrichedProduct> {

    private static final Logger log = LoggerFactory.getLogger(ProductItemProcessor.class);

    private final JdbcTemplate jdbcTemplate;

    public ProductItemProcessor(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public EnrichedProduct process(final Product product) {
        String loyalityData = null;
        try {
            loyalityData = jdbcTemplate.queryForObject(
                    "SELECT loyality_data FROM loyality_data WHERE product_sku = ?",
                    String.class,
                    product.productSku());
        } catch (EmptyResultDataAccessException e) {
            // no loyalty data for this SKU
        }

        EnrichedProduct enriched = new EnrichedProduct(
                product.productId(),
                product.productSku(),
                product.productName().toUpperCase(),
                product.productAmount(),
                product.productData(),
                loyalityData);

        log.debug("Enriched product: sku={}, name={}, loyalty={}", enriched.productSku(), enriched.productName(), enriched.loyalityData());
        return enriched;
    }
}
