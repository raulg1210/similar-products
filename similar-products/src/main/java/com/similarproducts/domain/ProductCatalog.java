package com.similarproducts.domain;

import java.util.List;

/** Port to whatever provides product information. */
public interface ProductCatalog {

    /**
     * Ids of the products similar to the given one, ordered by similarity.
     *
     * @throws ProductNotFoundException if the given product does not exist
     */
    List<String> similarIds(String productId);

    Product product(String productId);
}
