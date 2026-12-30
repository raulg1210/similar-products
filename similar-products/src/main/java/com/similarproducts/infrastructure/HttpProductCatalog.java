package com.similarproducts.infrastructure;

import com.similarproducts.domain.CatalogUnavailableException;
import com.similarproducts.domain.Product;
import com.similarproducts.domain.ProductCatalog;
import com.similarproducts.domain.ProductNotFoundException;
import com.similarproducts.domain.ProductUnavailableException;
import com.similarproducts.domain.ProductUnavailableException.Reason;
import java.io.InterruptedIOException;
import java.util.List;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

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
            var ids = restClient.get().uri("/product/{productId}/similarids", productId).retrieve().body(IDS);
            if (ids == null) {
                throw new CatalogUnavailableException(productId, null);
            }
            return ids;
        } catch (HttpClientErrorException.NotFound e) {
            throw new ProductNotFoundException(productId);
        } catch (RestClientException e) {
            throw new CatalogUnavailableException(productId, e);
        }
    }

    @Override
    public Product product(String productId) {
        try {
            var product = restClient.get().uri("/product/{productId}", productId).retrieve().body(Product.class);
            if (product == null || product.id() == null || product.name() == null || product.price() == null) {
                throw new ProductUnavailableException(productId, Reason.ERROR, null);
            }
            return product;
        } catch (HttpClientErrorException.NotFound e) {
            throw new ProductUnavailableException(productId, Reason.NOT_FOUND, e);
        } catch (RestClientException e) {
            throw new ProductUnavailableException(productId, reasonOf(e), e);
        }
    }

    private static Reason reasonOf(Throwable failure) {
        for (var cause = failure; cause != null; cause = cause.getCause()) {
            // Socket, connect and connection pool timeouts are all InterruptedIOException.
            if (cause instanceof InterruptedIOException) {
                return Reason.TIMEOUT;
            }
        }
        return Reason.ERROR;
    }
}
