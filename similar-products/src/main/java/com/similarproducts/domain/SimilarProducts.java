package com.similarproducts.domain;

import java.util.List;

/**
 * @param products details, ordered by similarity
 * @param partial  true if any similar product had to be left out
 */
public record SimilarProducts(List<Product> products, boolean partial) {
}
