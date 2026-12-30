package com.similarproducts.api;

import com.similarproducts.application.GetSimilarProducts;
import com.similarproducts.domain.Product;
import java.util.List;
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
    List<Product> similar(@PathVariable String productId) {
        return getSimilarProducts.forProduct(productId);
    }
}
