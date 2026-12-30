package com.similarproducts.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.similarproducts.domain.Product;
import com.similarproducts.domain.ProductCatalog;
import com.similarproducts.domain.ProductNotFoundException;
import com.similarproducts.domain.ProductUnavailableException;
import com.similarproducts.domain.ProductUnavailableException.Reason;
import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class GetSimilarProductsTest {

    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    private final List<String> recorded = new CopyOnWriteArrayList<>();
    private final SimilarProductsMetrics metrics = new SimilarProductsMetrics() {
        @Override
        public void omitted(Reason reason) {
            recorded.add("omitted " + reason);
        }

        @Override
        public void answered(boolean partial) {
            recorded.add("answered partial=" + partial);
        }
    };

    @AfterEach
    void closeExecutor() {
        executor.close();
    }

    @Test
    void returnsDetailsInSimilarityOrder() {
        var useCase = useCase(List.of("3", "1", "2"), GetSimilarProductsTest::product);

        assertThat(useCase.forProduct("9").products()).extracting(Product::id).containsExactly("3", "1", "2");
    }

    @Test
    void asksForEachSimilarProductOnlyOnce() {
        var useCase = useCase(List.of("2", "3", "2"), GetSimilarProductsTest::product);

        assertThat(useCase.forProduct("9").products()).extracting(Product::id).containsExactly("2", "3");
    }

    @Test
    void returnsEmptyListWhenThereAreNoSimilarProducts() {
        var useCase = useCase(List.of(), GetSimilarProductsTest::product);

        assertThat(useCase.forProduct("9").products()).isEmpty();
        assertThat(useCase.forProduct("9").partial()).isFalse();
    }

    @Test
    void fetchesDetailsInParallel() {
        // Every call waits for the other two: a sequential implementation would time out.
        var barrier = new CyclicBarrier(3);
        var useCase = useCase(List.of("1", "2", "3"), id -> {
            await(barrier);
            return product(id);
        });

        assertThat(useCase.forProduct("9").products()).hasSize(3);
    }

    @Test
    void propagatesProductNotFound() {
        var catalog = new ProductCatalog() {
            @Override
            public List<String> similarIds(String productId) {
                throw new ProductNotFoundException(productId);
            }

            @Override
            public Product product(String productId) {
                throw new AssertionError("must not be called");
            }
        };

        assertThatThrownBy(() -> new GetSimilarProducts(catalog, executor, metrics).forProduct("9"))
                .isInstanceOf(ProductNotFoundException.class);
    }

    @Test
    void leavesOutUnavailableProductsAndMarksTheResultAsPartial() {
        var useCase = useCase(List.of("1", "2", "3"), id -> {
            if (id.equals("2")) {
                throw new ProductUnavailableException(id, Reason.TIMEOUT, null);
            }
            return product(id);
        });

        var result = useCase.forProduct("9");

        assertThat(result.products()).extracting(Product::id).containsExactly("1", "3");
        assertThat(result.partial()).isTrue();
    }

    @Test
    void returnsAnEmptyPartialResultWhenAllSimilarProductsFail() {
        var useCase = useCase(List.of("1", "2"), id -> {
            throw new ProductUnavailableException(id, Reason.ERROR, null);
        });

        var result = useCase.forProduct("9");

        assertThat(result.products()).isEmpty();
        assertThat(result.partial()).isTrue();
    }

    @Test
    void doesNotHideUnexpectedErrors() {
        var useCase = useCase(List.of("1"), id -> {
            throw new IllegalStateException("bug");
        });

        assertThatThrownBy(() -> useCase.forProduct("9")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void reportsWhatWasOmittedAndWhetherTheAnswerWasPartial() {
        useCase(List.of("1", "2"), id -> {
            if (id.equals("2")) {
                throw new ProductUnavailableException(id, Reason.NOT_FOUND, null);
            }
            return product(id);
        }).forProduct("9");

        assertThat(recorded).containsExactly("omitted NOT_FOUND", "answered partial=true");
    }

    private GetSimilarProducts useCase(List<String> ids, Function<String, Product> details) {
        var catalog = new ProductCatalog() {
            @Override
            public List<String> similarIds(String productId) {
                return ids;
            }

            @Override
            public Product product(String productId) {
                return details.apply(productId);
            }
        };
        return new GetSimilarProducts(catalog, executor, metrics);
    }

    private static Product product(String id) {
        return new Product(id, "Product " + id, BigDecimal.TEN, true);
    }

    private static void await(CyclicBarrier barrier) {
        try {
            barrier.await(2, TimeUnit.SECONDS);
        } catch (InterruptedException | BrokenBarrierException | TimeoutException e) {
            throw new AssertionError("calls did not run in parallel", e);
        }
    }
}
