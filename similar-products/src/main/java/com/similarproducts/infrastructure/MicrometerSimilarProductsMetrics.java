package com.similarproducts.infrastructure;

import com.similarproducts.application.SimilarProductsMetrics;
import com.similarproducts.domain.ProductUnavailableException.Reason;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

/** No product ids in tags: each one would create a new time series. */
@Component
class MicrometerSimilarProductsMetrics implements SimilarProductsMetrics {

    private final MeterRegistry registry;
    private final DistributionSummary partialAnswers;

    MicrometerSimilarProductsMetrics(MeterRegistry registry) {
        this.registry = registry;
        // Records 1 for partial and 0 for complete answers, so sum / count is the share of partial ones.
        this.partialAnswers = DistributionSummary.builder("similar.products.partial").register(registry);
    }

    @Override
    public void omitted(Reason reason) {
        registry.counter("similar.products.omitted", "reason", reason.name()).increment();
    }

    @Override
    public void answered(boolean partial) {
        partialAnswers.record(partial ? 1 : 0);
    }
}
