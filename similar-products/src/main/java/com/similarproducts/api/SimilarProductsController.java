package com.similarproducts.api;

import com.similarproducts.application.GetSimilarProducts;
import com.similarproducts.domain.Product;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
class SimilarProductsController {

    private final GetSimilarProducts getSimilarProducts;

    SimilarProductsController(GetSimilarProducts getSimilarProducts) {
        this.getSimilarProducts = getSimilarProducts;
    }

    @GetMapping("/product/{productId}/similar")
    ResponseEntity<List<Product>> similar(@PathVariable String productId) {
        var similar = getSimilarProducts.forProduct(productId);
        var response = ResponseEntity.ok();
        // The body keeps the agreed contract; the header tells the client that something is missing.
        if (similar.partial()) {
            response.header("X-Partial-Response", "true");
        }
        return response.body(similar.products());
    }
}
