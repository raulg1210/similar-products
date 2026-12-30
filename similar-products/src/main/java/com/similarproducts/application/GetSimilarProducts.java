package com.similarproducts.application;

import com.similarproducts.domain.Product;
import com.similarproducts.domain.ProductCatalog;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;

/** Details of the products similar to a given one, ordered by similarity. */
public class GetSimilarProducts {

    private final ProductCatalog catalog;
    private final Executor executor;

    public GetSimilarProducts(ProductCatalog catalog, Executor executor) {
        this.catalog = catalog;
        this.executor = executor;
    }

    public List<Product> forProduct(String productId) {
        // All calls are started before waiting for any of them, so they run in parallel.
        var pending = catalog.similarIds(productId).stream()
                .distinct()
                .map(id -> CompletableFuture.supplyAsync(() -> catalog.product(id), executor))
                .toList();

        return pending.stream().map(GetSimilarProducts::await).toList();
    }

    private static Product await(CompletableFuture<Product> future) {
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
