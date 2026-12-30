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
import java.util.function.Function;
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
        return cached(similarIds, productId, delegate::similarIds, ProductNotFoundException.class);
    }

    @Override
    public Product product(String productId) {
        return cached(products, productId, delegate::product, ProductUnavailableException.class);
    }

    /** @param worthRemembering failures that are cached; any other one is thrown and forgotten */
    private static <T> T cached(AsyncCache<String, Answer<T>> cache, String key, Function<String, T> loader,
            Class<? extends RuntimeException> worthRemembering) {
        Supplier<Answer<T>> load = () -> {
            try {
                return new Answer<>(loader.apply(key), null);
            } catch (RuntimeException e) {
                if (worthRemembering.isInstance(e)) {
                    return new Answer<>(null, e);
                }
                throw e;
            }
        };
        Answer<T> answer;
        try {
            answer = cache.get(key, (id, executor) -> CompletableFuture.supplyAsync(load, executor)).join();
        } catch (CompletionException e) {
            // The cache drops failed futures by itself.
            if (e.getCause() instanceof RuntimeException cause) {
                throw cause;
            }
            throw e;
        }
        if (answer.failure() != null) {
            throw answer.failure();
        }
        return answer.value();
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
