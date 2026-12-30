package com.similarproducts.infrastructure;

import com.github.benmanes.caffeine.cache.AsyncCache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Expiry;
import com.github.benmanes.caffeine.cache.Ticker;
import com.similarproducts.domain.Product;
import com.similarproducts.domain.ProductCatalog;
import com.similarproducts.domain.ProductNotFoundException;
import com.similarproducts.domain.ProductUnavailableException;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.function.Supplier;

/**
 * Decorator that reuses answers of another {@link ProductCatalog}.
 *
 * <p>Correct data lives for the TTL. Failing or missing products are remembered for the shorter failure TTL.
 * A failure of the similar ids is not remembered, as it would repeat a 502. Simultaneous requests for the
 * same id share a single call: an {@link AsyncCache} stores the pending result, so nobody blocks inside the
 * cache while it loads.
 */
class CachedProductCatalog implements ProductCatalog {

    /** Either a value or a failure worth remembering. */
    private record Answer<T>(T value, RuntimeException failure) {
    }

    private final ProductCatalog delegate;
    private final AsyncCache<String, Answer<List<String>>> similarIds;
    private final AsyncCache<String, Answer<Product>> products;

    CachedProductCatalog(ProductCatalog delegate, CacheProperties properties, Executor executor, Ticker ticker) {
        this.delegate = delegate;
        this.similarIds = newCache(properties, executor, ticker);
        this.products = newCache(properties, executor, ticker);
    }

    @Override
    public List<String> similarIds(String productId) {
        var answer = get(similarIds, productId, () -> {
            try {
                return new Answer<>(delegate.similarIds(productId), null);
            } catch (ProductNotFoundException e) {
                return new Answer<>(null, e);
            }
        });
        if (answer.failure() != null) {
            throw new ProductNotFoundException(productId);
        }
        return answer.value();
    }

    @Override
    public Product product(String productId) {
        var answer = get(products, productId, () -> {
            try {
                return new Answer<>(delegate.product(productId), null);
            } catch (ProductUnavailableException e) {
                return new Answer<>(null, e);
            }
        });
        if (answer.failure() instanceof ProductUnavailableException failure) {
            throw new ProductUnavailableException(productId, failure.reason(), failure);
        }
        return answer.value();
    }

    private static <T> T get(AsyncCache<String, T> cache, String key, Supplier<T> loader) {
        try {
            return cache.get(key, (id, executor) -> CompletableFuture.supplyAsync(loader, executor)).join();
        } catch (CompletionException e) {
            // Unexpected errors are not cached: the cache drops failed futures by itself.
            if (e.getCause() instanceof RuntimeException cause) {
                throw cause;
            }
            throw e;
        }
    }

    private static <T> AsyncCache<String, Answer<T>> newCache(CacheProperties properties, Executor executor,
            Ticker ticker) {
        return Caffeine.newBuilder()
                .maximumSize(properties.maxSize())
                .executor(executor)
                .ticker(ticker)
                .expireAfter(Expiry.<String, Answer<T>>creating((key, answer) ->
                        answer.failure() == null ? properties.ttl() : properties.failureTtl()))
                .buildAsync();
    }
}
