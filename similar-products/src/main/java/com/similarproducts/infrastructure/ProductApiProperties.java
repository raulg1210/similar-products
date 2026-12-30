package com.similarproducts.infrastructure;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * How to reach the existing product APIs.
 *
 * @param connectTimeout max time to open a connection
 * @param readTimeout    max time waiting for the response
 * @param poolTimeout    max time waiting for a free connection
 * @param maxConnections max simultaneous calls; virtual threads do not limit them by themselves
 */
@ConfigurationProperties("similar-products.api")
record ProductApiProperties(String baseUrl, Duration connectTimeout, Duration readTimeout,
        Duration poolTimeout, int maxConnections) {
}
