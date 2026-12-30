package com.similarproducts.infrastructure;

import com.similarproducts.application.GetSimilarProducts;
import com.similarproducts.domain.ProductCatalog;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

/** Wires the use case to its adapters, so that domain and application stay free of Spring. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(ProductApiProperties.class)
class ProductCatalogConfiguration {

    @Bean
    ProductCatalog productCatalog(RestClient.Builder builder, ProductApiProperties properties) {
        return new HttpProductCatalog(builder.baseUrl(properties.baseUrl()).build());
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
