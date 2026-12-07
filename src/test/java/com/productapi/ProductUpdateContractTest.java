package com.productapi;

import tools.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.productapi.dto.ProductDTO;
import com.productapi.service.ProductService;
import feign.FeignException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import java.util.List;
import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "productapi.write-token=synthetic-fixture-token-not-a-secret-123")
@AutoConfigureMockMvc
class ProductUpdateContractTest {
    private static final WireMockServer upstream = new WireMockServer(options().dynamicPort().bindAddress("127.0.0.1"));
    static { upstream.start(); }

    @DynamicPropertySource
    static void localUpstream(DynamicPropertyRegistry registry) {
        registry.add("productapi.base-url", upstream::baseUrl);
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired ProductService service;

    @BeforeEach void reset() { upstream.resetAll(); }
    @AfterAll static void shutdown() { upstream.stop(); }

    private ProductDTO fixture() {
        return new ProductDTO(42L, "Synthetic product", "Fixture", 19.25, 0, 4, 10,
            "Fixture brand", "Fixture category", "", List.of());
    }

    @Test void sendsUpdateBodyAndReturnsUpstreamResponse() throws Exception {
        String request = mapper.writeValueAsString(fixture());
        upstream.stubFor(com.github.tomakehurst.wiremock.client.WireMock.put(urlEqualTo("/products/42"))
            .withHeader("Content-Type", containing("application/json"))
            .withRequestBody(equalToJson(request))
            .willReturn(okJson(request)));
        mvc.perform(put("/products/42").header("Authorization", "Bearer synthetic-fixture-token-not-a-secret-123").contentType(MediaType.APPLICATION_JSON).content(request))
            .andExpect(status().isOk()).andExpect(jsonPath("$.title").value("Synthetic product"))
            .andExpect(jsonPath("$.price").value(19.25));
        upstream.verify(1, putRequestedFor(urlEqualTo("/products/42")).withRequestBody(equalToJson(request)));
    }

    @Test void propagatesUpstreamNotFoundWithoutSuccessfulResult() {
        upstream.stubFor(com.github.tomakehurst.wiremock.client.WireMock.put(urlEqualTo("/products/42"))
            .willReturn(aResponse().withStatus(404)));
        assertThrows(FeignException.NotFound.class, () -> service.updateProduct(42L, fixture()));
        upstream.verify(1, putRequestedFor(urlEqualTo("/products/42")));
    }

    @Test void propagatesUpstreamServerErrorWithoutSuccessfulResult() {
        upstream.stubFor(com.github.tomakehurst.wiremock.client.WireMock.put(urlEqualTo("/products/42"))
            .willReturn(aResponse().withStatus(500)));
        assertThrows(FeignException.InternalServerError.class, () -> service.updateProduct(42L, fixture()));
        upstream.verify(1, putRequestedFor(urlEqualTo("/products/42")));
    }
}
