package com.similarproducts.infrastructure;

import com.similarproducts.domain.Product;
import com.similarproducts.domain.ProductCatalog;
import com.similarproducts.domain.ProductNotFoundException;
import java.util.List;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

/** {@link ProductCatalog} backed by the existing product APIs. */
class HttpProductCatalog implements ProductCatalog {

    private static final ParameterizedTypeReference<List<String>> IDS = new ParameterizedTypeReference<>() {
    };

    private final RestClient restClient;

    HttpProductCatalog(RestClient restClient) {
        this.restClient = restClient;
    }

    @Override
    public List<String> similarIds(String productId) {
        try {
            return restClient.get().uri("/product/{productId}/similarids", productId).retrieve().body(IDS);
        } catch (HttpClientErrorException.NotFound e) {
            throw new ProductNotFoundException(productId);
        }
    }

    @Override
    public Product product(String productId) {
        return restClient.get().uri("/product/{productId}", productId).retrieve().body(Product.class);
    }
}
