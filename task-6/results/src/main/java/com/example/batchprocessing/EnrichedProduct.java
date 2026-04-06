package com.example.batchprocessing;

/**
 * Product enriched with loyalty data — used as the output of the processor and input to the writer.
 */
public record EnrichedProduct(
        Long productId,
        Long productSku,
        String productName,
        Long productAmount,
        String productData,
        String loyalityData) {
}
