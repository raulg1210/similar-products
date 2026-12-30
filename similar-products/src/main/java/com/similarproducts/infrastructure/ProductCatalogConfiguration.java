package com.similarproducts.infrastructure;

import com.github.benmanes.caffeine.cache.Ticker;
import com.similarproducts.application.GetSimilarProducts;
import com.similarproducts.domain.ProductCatalog;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.core5.util.Timeout;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** Wires the use case to its adapters, so that domain and application stay free of Spring. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({ProductApiProperties.class, CacheProperties.class})
class ProductCatalogConfiguration {

    @Bean
    ProductCatalog productCatalog(RestClient.Builder builder, ProductApiProperties properties,
            CacheProperties cache, ExecutorService productCallsExecutor) {
        var http = new HttpProductCatalog(builder
                .baseUrl(properties.baseUrl())
                .requestFactory(requestFactory(properties))
                .build());
        return cache.enabled()
                ? new CachedProductCatalog(http, cache, productCallsExecutor, Ticker.systemTicker())
                : http;
    }

    private static HttpComponentsClientHttpRequestFactory requestFactory(ProductApiProperties properties) {
        var connections = PoolingHttpClientConnectionManagerBuilder.create()
                .setMaxConnTotal(properties.maxConnections())
                .setMaxConnPerRoute(properties.maxConnections())
                .setDefaultConnectionConfig(ConnectionConfig.custom()
                        .setConnectTimeout(Timeout.of(properties.connectTimeout()))
                        .setSocketTimeout(Timeout.of(properties.readTimeout()))
                        .build())
                .build();
        var client = HttpClients.custom()
                .setConnectionManager(connections)
                .setDefaultRequestConfig(RequestConfig.custom()
                        .setConnectionRequestTimeout(Timeout.of(properties.poolTimeout()))
                        .setResponseTimeout(Timeout.of(properties.readTimeout()))
                        .build())
                // A retry would multiply the waiting time and the load on a struggling API.
                .disableAutomaticRetries()
                .build();
        return new HttpComponentsClientHttpRequestFactory(client);
    }

    @Bean(destroyMethod = "close")
    ExecutorService productCallsExecutor() {
        return Executors.newVirtualThreadPerTaskExecutor();
    }

    @Bean
    GetSimilarProducts getSimilarProducts(ProductCatalog catalog, ExecutorService productCallsExecutor) {
        return new GetSimilarProducts(catalog, productCallsExecutor);
    }
}
