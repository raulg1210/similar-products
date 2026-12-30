package com.similarproducts.application;

import com.similarproducts.domain.Product;
import com.similarproducts.domain.ProductCatalog;
import com.similarproducts.domain.ProductUnavailableException;
import com.similarproducts.domain.SimilarProducts;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Details of the products similar to a given one, ordered by similarity. */
public class GetSimilarProducts {

    private static final Logger log = LoggerFactory.getLogger(GetSimilarProducts.class);

    private final ProductCatalog catalog;
    private final Executor executor;
    private final SimilarProductsMetrics metrics;

    public GetSimilarProducts(ProductCatalog catalog, Executor executor, SimilarProductsMetrics metrics) {
        this.catalog = catalog;
        this.executor = executor;
        this.metrics = metrics;
    }

    public SimilarProducts forProduct(String productId) {
        // All calls are started before waiting for any of them, so they run in parallel.
        var pending = catalog.similarIds(productId).stream()
                .distinct()
                .map(id -> CompletableFuture.supplyAsync(() -> find(productId, id), executor))
                .toList();

        var results = pending.stream().map(GetSimilarProducts::await).toList();
        var products = results.stream().flatMap(Optional::stream).toList();
        var partial = products.size() < results.size();
        metrics.answered(partial);
        return new SimilarProducts(products, partial);
    }

    /** A similar product is complementary information: if it fails, it is left out, never silently. */
    private Optional<Product> find(String requestedId, String similarId) {
        try {
            return Optional.of(catalog.product(similarId));
        } catch (ProductUnavailableException e) {
            metrics.omitted(e.reason());
            // Debug: the failing call itself is already logged as a warning, once, by the adapter.
            log.atDebug()
                    .addKeyValue("productId", requestedId)
                    .addKeyValue("similarId", similarId)
                    .addKeyValue("reason", e.reason())
                    .log("Similar product omitted");
            return Optional.empty();
        }
    }

    private static <T> T await(CompletableFuture<T> future) {
        try {
            return future.join();
        } catch (CompletionException e) {
            if (e.getCause() instanceof RuntimeException cause) {
                throw cause;
            }
            throw e;
        }
    }
}
