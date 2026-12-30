package com.similarproducts;

import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.notFound;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.serverError;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.client.RestTestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SimilarProductsApiTest {

    @RegisterExtension
    static final WireMockExtension existingApis =
            WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

    @DynamicPropertySource
    static void pointToWireMock(DynamicPropertyRegistry registry) {
        registry.add("similar-products.api.base-url", existingApis::baseUrl);
        registry.add("similar-products.api.read-timeout", () -> "300ms");
        // Test traffic must not end up in the dashboard.
        registry.add("management.influx.metrics.export.enabled", () -> "false");
    }

    private static final String SHIRT = """
            {"id":"1","name":"Shirt","price":9.99,"availability":true}""";

    @LocalServerPort
    int port;

    @Test
    void returnsTheDetailOfEachSimilarProductInOrder() {
        // As in the provided mocks, the ids come as numbers.
        existingApis.stubFor(get("/product/1/similarids").willReturn(okJson("[3,2]")));
        existingApis.stubFor(get("/product/2").willReturn(okJson(
                """
                {"id":"2","name":"Dress","price":19.99,"availability":true}""")));
        existingApis.stubFor(get("/product/3").willReturn(okJson(
                """
                {"id":"3","name":"Blazer","price":29.99,"availability":false}""")
                .withFixedDelay(100)));

        call("/product/1/similar")
                .expectStatus().isOk()
                .expectHeader().doesNotExist("X-Partial-Response")
                .expectBody().json("""
                        [{"id":"3","name":"Blazer","price":29.99,"availability":false},
                         {"id":"2","name":"Dress","price":19.99,"availability":true}]""", JsonCompareMode.STRICT);
    }

    @Test
    void returnsNotFoundWhenTheProductDoesNotExist() {
        existingApis.stubFor(get("/product/99/similarids").willReturn(notFound()));

        call("/product/99/similar").expectStatus().isNotFound();
    }

    @Test
    void leavesOutSimilarProductsThatFailOrAreTooSlow() {
        existingApis.stubFor(get("/product/4/similarids").willReturn(okJson("[1,5,6,7]")));
        existingApis.stubFor(get("/product/1").willReturn(okJson(SHIRT)));
        existingApis.stubFor(get("/product/5").willReturn(notFound()));
        existingApis.stubFor(get("/product/6").willReturn(serverError()));
        existingApis.stubFor(get("/product/7").willReturn(okJson(SHIRT).withFixedDelay(2000)));

        call("/product/4/similar")
                .expectStatus().isOk()
                .expectHeader().valueEquals("X-Partial-Response", "true")
                .expectHeader().exists("X-Trace-Id")
                .expectBody().json("[" + SHIRT + "]", JsonCompareMode.STRICT);
    }

    @Test
    void returnsBadGatewayWhenTheSimilarIdsFail() {
        existingApis.stubFor(get("/product/8/similarids").willReturn(serverError()));

        call("/product/8/similar").expectStatus().isEqualTo(HttpStatus.BAD_GATEWAY);
    }

    @Test
    void returnsBadGatewayWhenTheSimilarIdsAreTooSlow() {
        existingApis.stubFor(get("/product/10/similarids").willReturn(okJson("[1]").withFixedDelay(2000)));

        call("/product/10/similar").expectStatus().isEqualTo(HttpStatus.BAD_GATEWAY);
    }

    @Test
    void doesNotCallTheExistingApisAgainForCachedData() {
        existingApis.stubFor(get("/product/20/similarids").willReturn(okJson("[21]")));
        existingApis.stubFor(get("/product/21").willReturn(okJson(SHIRT)));

        call("/product/20/similar");
        call("/product/20/similar").expectStatus().isOk();
        existingApis.verify(1, getRequestedFor(urlEqualTo("/product/20/similarids")));
        existingApis.verify(1, getRequestedFor(urlEqualTo("/product/21")));
    }

    private RestTestClient.ResponseSpec call(String path) {
        return RestTestClient.bindToServer().baseUrl("http://localhost:" + port).build().get().uri(path).exchange();
    }
}
