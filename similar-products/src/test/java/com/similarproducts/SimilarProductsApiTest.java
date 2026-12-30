package com.similarproducts;

import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.notFound;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.serverError;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.json.JsonAssert;
import org.springframework.test.json.JsonCompareMode;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SimilarProductsApiTest {

    @RegisterExtension
    static final WireMockExtension existingApis =
            WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

    @DynamicPropertySource
    static void pointToWireMock(DynamicPropertyRegistry registry) {
        registry.add("similar-products.api.base-url", existingApis::baseUrl);
        registry.add("similar-products.api.read-timeout", () -> "300ms");
    }

    private static final String SHIRT = """
            {"id":"1","name":"Shirt","price":9.99,"availability":true}""";

    @LocalServerPort
    int port;

    @Test
    void returnsTheDetailOfEachSimilarProductInOrder() throws Exception {
        // As in the provided mocks, the ids come as numbers.
        existingApis.stubFor(get("/product/1/similarids").willReturn(okJson("[3,2]")));
        existingApis.stubFor(get("/product/2").willReturn(okJson(
                """
                {"id":"2","name":"Dress","price":19.99,"availability":true}""")));
        existingApis.stubFor(get("/product/3").willReturn(okJson(
                """
                {"id":"3","name":"Blazer","price":29.99,"availability":false}""")
                .withFixedDelay(100)));

        var response = call("/product/1/similar");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("X-Partial-Response")).isEmpty();
        JsonAssert.comparator(JsonCompareMode.STRICT).assertIsMatch(
                """
                [{"id":"3","name":"Blazer","price":29.99,"availability":false},
                 {"id":"2","name":"Dress","price":19.99,"availability":true}]""",
                response.body());
    }

    @Test
    void returnsNotFoundWhenTheProductDoesNotExist() throws Exception {
        existingApis.stubFor(get("/product/99/similarids").willReturn(notFound()));

        assertThat(call("/product/99/similar").statusCode()).isEqualTo(404);
    }

    @Test
    void leavesOutSimilarProductsThatFailOrAreTooSlow() throws Exception {
        existingApis.stubFor(get("/product/4/similarids").willReturn(okJson("[1,5,6,7]")));
        existingApis.stubFor(get("/product/1").willReturn(okJson(SHIRT)));
        existingApis.stubFor(get("/product/5").willReturn(notFound()));
        existingApis.stubFor(get("/product/6").willReturn(serverError()));
        existingApis.stubFor(get("/product/7").willReturn(okJson(SHIRT).withFixedDelay(2000)));

        var response = call("/product/4/similar");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("X-Partial-Response")).hasValue("true");
        JsonAssert.comparator(JsonCompareMode.STRICT).assertIsMatch("[" + SHIRT + "]", response.body());
    }

    @Test
    void returnsBadGatewayWhenTheSimilarIdsFail() throws Exception {
        existingApis.stubFor(get("/product/8/similarids").willReturn(serverError()));

        assertThat(call("/product/8/similar").statusCode()).isEqualTo(502);
    }

    @Test
    void returnsBadGatewayWhenTheSimilarIdsAreTooSlow() throws Exception {
        existingApis.stubFor(get("/product/10/similarids").willReturn(okJson("[1]").withFixedDelay(2000)));

        assertThat(call("/product/10/similar").statusCode()).isEqualTo(502);
    }

    @Test
    void doesNotCallTheExistingApisAgainForCachedData() throws Exception {
        existingApis.stubFor(get("/product/20/similarids").willReturn(okJson("[21]")));
        existingApis.stubFor(get("/product/21").willReturn(okJson(SHIRT)));

        call("/product/20/similar");
        var second = call("/product/20/similar");

        assertThat(second.statusCode()).isEqualTo(200);
        existingApis.verify(1, getRequestedFor(urlEqualTo("/product/20/similarids")));
        existingApis.verify(1, getRequestedFor(urlEqualTo("/product/21")));
    }

    private HttpResponse<String> call(String path) throws IOException, InterruptedException {
        try (var client = HttpClient.newHttpClient()) {
            var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).build();
            return client.send(request, HttpResponse.BodyHandlers.ofString());
        }
    }
}
