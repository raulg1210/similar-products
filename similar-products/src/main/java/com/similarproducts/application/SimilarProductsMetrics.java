package com.similarproducts.application;

import com.similarproducts.domain.ProductUnavailableException.Reason;

/** What the use case reports about its own behaviour. */
public interface SimilarProductsMetrics {

    void omitted(Reason reason);

    void answered(boolean partial);
}
