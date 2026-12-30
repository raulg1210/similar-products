package com.similarproducts.infrastructure;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param enabled    false to call the existing APIs every time
 * @param ttl        how long correct data is reused
 * @param failureTtl how long a failing or missing product is not asked for again; zero disables it
 * @param maxSize    max entries of each cache
 */
@ConfigurationProperties("similar-products.cache")
record CacheProperties(boolean enabled, Duration ttl, Duration failureTtl, long maxSize) {
}
