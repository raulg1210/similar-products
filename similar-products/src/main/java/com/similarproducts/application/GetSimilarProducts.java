package com.similarproducts.application;

import com.similarproducts.domain.Product;
import com.similarproducts.domain.ProductCatalog;
import com.similarproducts.domain.ProductUnavailableException;
import com.similarproducts.domain.SimilarProducts;
import java.util.List;
import java.util.Objects;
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

    public GetSimilarProducts(ProductCatalog catalog, Executor executor) {
        this.catalog = catalog;
        this.executor = executor;
    }

    public SimilarProducts forProduct(String productId) {
        // All calls are started before waiting for any of them, so they run in parallel.
        var pending = catalog.similarIds(productId).stream()
                .distinct()
                .map(id -> CompletableFuture.supplyAsync(() -> find(productId, id), executor))
                .toList();

        var results = pending.stream().map(GetSimilarProducts::await).toList();
        var products = results.stream().flatMap(Optional::stream).toList();
        return new SimilarProducts(products, products.size() < results.size());
    }

    /** A similar product is complementary information: if it fails, it is left out, never silently. */
    private Optional<Product> find(String requestedId, String similarId) {
        try {
            return Optional.of(Objects.requireNonNull(catalog.product(similarId)));
        } catch (ProductUnavailableException e) {
            log.warn("Similar product omitted: productId={} similarId={} reason={}",
                    requestedId, similarId, e.reason());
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
