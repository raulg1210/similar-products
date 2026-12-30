package com.similarproducts.infrastructure;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Where the existing product APIs live. */
@ConfigurationProperties("similar-products.api")
record ProductApiProperties(String baseUrl) {
}
