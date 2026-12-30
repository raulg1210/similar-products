package com.similarproducts.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.similarproducts.domain.CatalogUnavailableException;
import com.similarproducts.domain.Product;
import com.similarproducts.domain.ProductCatalog;
import com.similarproducts.domain.ProductNotFoundException;
import com.similarproducts.domain.ProductUnavailableException;
import com.similarproducts.domain.ProductUnavailableException.Reason;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class CachedProductCatalogTest {

    private static final CacheProperties PROPERTIES =
            new CacheProperties(true, Duration.ofSeconds(30), Duration.ofSeconds(10), 100);

    private final FakeCatalog delegate = new FakeCatalog();
    private final AtomicLong nanos = new AtomicLong();
    // Loading in the calling thread keeps the expiration tests deterministic.
    private final CachedProductCatalog cache =
            new CachedProductCatalog(delegate, PROPERTIES, Runnable::run, nanos::get);

    @Test
    void reusesCorrectDataUntilTheTtlExpires() {
        cache.product("1");
        cache.similarIds("1");
        advance(29);
        assertThat(cache.product("1").id()).isEqualTo("1");
        assertThat(cache.similarIds("1")).containsExactly("2");
        assertThat(delegate.calls).hasValue(2);

        advance(2);
        cache.product("1");
        assertThat(delegate.calls).hasValue(3);
    }

    @Test
    void remembersAnUnavailableProductForTheFailureTtl() {
        delegate.productFailure = new ProductUnavailableException("1", Reason.TIMEOUT, null);

        assertUnavailableByTimeout();
        advance(9);
        assertUnavailableByTimeout();
        assertThat(delegate.calls).hasValue(1);

        advance(2);
        delegate.productFailure = null;
        assertThat(cache.product("1").id()).isEqualTo("1");
    }

    @Test
    void remembersThatAProductDoesNotExist() {
        delegate.idsFailure = new ProductNotFoundException("1");

        assertThatThrownBy(() -> cache.similarIds("1")).isInstanceOf(ProductNotFoundException.class);
        assertThatThrownBy(() -> cache.similarIds("1")).isInstanceOf(ProductNotFoundException.class);
        assertThat(delegate.calls).hasValue(1);
    }

    @Test
    void doesNotRememberThatTheSimilarIdsFailed() {
        delegate.idsFailure = new CatalogUnavailableException("1", null);

        assertThatThrownBy(() -> cache.similarIds("1")).isInstanceOf(CatalogUnavailableException.class);
        delegate.idsFailure = null;

        assertThat(cache.similarIds("1")).containsExactly("2");
    }

    @Test
    void doesNotRememberUnexpectedErrors() {
        delegate.productFailure = new IllegalStateException("bug");

        assertThatThrownBy(() -> cache.product("1")).isInstanceOf(IllegalStateException.class);
        delegate.productFailure = null;

        assertThat(cache.product("1").id()).isEqualTo("1");
    }

    @Test
    void canBeToldNotToRememberFailures() {
        var noFailures = new CachedProductCatalog(delegate,
                new CacheProperties(true, Duration.ofSeconds(30), Duration.ZERO, 100), Runnable::run, nanos::get);
        delegate.productFailure = new ProductUnavailableException("1", Reason.ERROR, null);

        assertThatThrownBy(() -> noFailures.product("1")).isInstanceOf(ProductUnavailableException.class);
        assertThatThrownBy(() -> noFailures.product("1")).isInstanceOf(ProductUnavailableException.class);

        assertThat(delegate.calls).hasValue(2);
    }

    @Test
    void makesASingleCallForSimultaneousRequests() throws Exception {
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var shared = new CachedProductCatalog(delegate, PROPERTIES, executor, System::nanoTime);
            delegate.release = new CountDownLatch(1);

            var requests = IntStream.range(0, 50)
                    .mapToObj(i -> executor.submit(() -> shared.product("1")))
                    .toList();
            delegate.release.countDown();

            for (var request : requests) {
                assertThat(request.get(2, TimeUnit.SECONDS).id()).isEqualTo("1");
            }
            assertThat(delegate.calls).hasValue(1);
        }
    }

    private void assertUnavailableByTimeout() {
        assertThatThrownBy(() -> cache.product("1"))
                .isInstanceOfSatisfying(ProductUnavailableException.class,
                        e -> assertThat(e.reason()).isEqualTo(Reason.TIMEOUT));
    }

    private void advance(int seconds) {
        nanos.addAndGet(Duration.ofSeconds(seconds).toNanos());
    }

    private static class FakeCatalog implements ProductCatalog {

        final AtomicInteger calls = new AtomicInteger();
        volatile RuntimeException idsFailure;
        volatile RuntimeException productFailure;
        volatile CountDownLatch release;

        @Override
        public List<String> similarIds(String productId) {
            calls.incrementAndGet();
            if (idsFailure != null) {
                throw idsFailure;
            }
            return List.of("2");
        }

        @Override
        public Product product(String productId) {
            calls.incrementAndGet();
            if (release != null) {
                try {
                    release.await(2, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    throw new AssertionError(e);
                }
            }
            if (productFailure != null) {
                throw productFailure;
            }
            return new Product(productId, "Product " + productId, BigDecimal.TEN, true);
        }
    }
}
