package com.productapi;

import com.github.tomakehurst.wiremock.WireMockServer;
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

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "productapi.write-token=synthetic-fixture-token-not-a-secret-123")
@AutoConfigureMockMvc
class UpstreamResilienceTest {
    private static final WireMockServer UPSTREAM = new WireMockServer(options().dynamicPort().bindAddress("127.0.0.1"));
    static { UPSTREAM.start(); }
    private static final String PATH = "/products/42";
    private static final String MARKER = "SYNTHETIC_UPSTREAM_PRIVATE_MARKER";

    @DynamicPropertySource static void localUpstream(DynamicPropertyRegistry registry) {
        registry.add("productapi.base-url", UPSTREAM::baseUrl);
        registry.add("spring.cloud.openfeign.client.config.productapi.connectTimeout", () -> 1000);
        registry.add("spring.cloud.openfeign.client.config.productapi.readTimeout", () -> 1000);
    }

    @Autowired MockMvc mvc;
    @BeforeEach void reset() { UPSTREAM.resetAll(); }
    @AfterAll static void stop() { UPSTREAM.stop(); }

    @Test void notFoundIsMappedWithoutUpstreamBody() throws Exception {
        UPSTREAM.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo(PATH))
                .willReturn(aResponse().withStatus(404).withBody(MARKER)));
        mvc.perform(get(PATH)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(content().string(not(containsString(MARKER))));
    }

    @Test void upstreamServerErrorIsSanitized() throws Exception {
        UPSTREAM.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo(PATH))
                .willReturn(aResponse().withStatus(500).withBody(MARKER)));
        mvc.perform(get(PATH)).andExpect(status().isBadGateway())
                .andExpect(content().string(not(containsString(MARKER))));
    }

    @Test void upstreamRateLimitMapsToUnavailable() throws Exception {
        UPSTREAM.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo(PATH))
                .willReturn(aResponse().withStatus(429).withHeader("Retry-After", "1")));
        mvc.perform(get(PATH)).andExpect(status().isServiceUnavailable());
        UPSTREAM.verify(1, getRequestedFor(urlEqualTo(PATH)));
    }

    @Test void invalidJsonIsBadGateway() throws Exception {
        UPSTREAM.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo(PATH))
                .willReturn(okJson("{broken")));
        mvc.perform(get(PATH)).andExpect(status().isBadGateway());
    }

    @Test void emptyBodyIsBadGateway() throws Exception {
        UPSTREAM.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo(PATH))
                .willReturn(aResponse().withStatus(204)));
        mvc.perform(get(PATH)).andExpect(status().isBadGateway());
    }

    @Test void missingProductListIsBadGateway() throws Exception {
        UPSTREAM.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo("/products"))
                .willReturn(okJson("{}")));
        mvc.perform(get("/products")).andExpect(status().isBadGateway());
    }

    @Test void mutationTimeoutIsNotRetried() throws Exception {
        UPSTREAM.stubFor(com.github.tomakehurst.wiremock.client.WireMock.put(urlEqualTo(PATH))
                .willReturn(okJson("{\"id\":42}").withFixedDelay(2500)));
        mvc.perform(put(PATH).header("Authorization", "Bearer synthetic-fixture-token-not-a-secret-123").contentType(MediaType.APPLICATION_JSON).content("{\"id\":42,\"title\":\"Synthetic\"}"))
                .andExpect(status().isGatewayTimeout()).andExpect(jsonPath("$.mutationOutcome").value("UNKNOWN"));
        UPSTREAM.verify(1, putRequestedFor(urlEqualTo(PATH)));
    }

    @Test void successfulEmptyListIsPreserved() throws Exception {
        UPSTREAM.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo("/products"))
                .willReturn(okJson("{\"products\":[]}")));
        mvc.perform(get("/products")).andExpect(status().isOk())
                .andExpect(content().json("[]"));
    }
    @Test void additiveUpstreamFieldsAndMissingOptionalPrimitivesStayCompatible() throws Exception {
        UPSTREAM.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo(PATH))
                .willReturn(okJson("{\"id\":42,\"title\":\"Synthetic\",\"newField\":{\"example\":true}}")));
        mvc.perform(get(PATH)).andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(42)).andExpect(jsonPath("$.price").value(0));
        UPSTREAM.verify(1, getRequestedFor(urlEqualTo(PATH)));
    }

    @Test void createKeepsLegacyPartialBodyAndSingleUpstreamRequest() throws Exception {
        UPSTREAM.stubFor(com.github.tomakehurst.wiremock.client.WireMock.post(urlEqualTo("/products/add"))
                .withRequestBody(matchingJsonPath("$.title",equalTo("Synthetic")))
                .willReturn(okJson("{\"id\":43,\"title\":\"Synthetic\",\"price\":19.25}")));
        mvc.perform(post("/products/add").header("Authorization", "Bearer synthetic-fixture-token-not-a-secret-123").contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"Synthetic\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(43))
                .andExpect(jsonPath("$.price").value(19.25));
        UPSTREAM.verify(1,postRequestedFor(urlEqualTo("/products/add")));
    }

    @Test void deleteKeepsSingleUpstreamRequestAndAdditiveResponse() throws Exception {
        UPSTREAM.stubFor(com.github.tomakehurst.wiremock.client.WireMock.delete(urlEqualTo(PATH))
                .willReturn(okJson("{\"id\":42,\"isDeleted\":true}")));
        mvc.perform(delete(PATH).header("Authorization", "Bearer synthetic-fixture-token-not-a-secret-123")).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(42));
        UPSTREAM.verify(1,deleteRequestedFor(urlEqualTo(PATH)));
    }

    @Test void rejectsUnauthenticatedMutationBeforeUpstream() throws Exception {
        mvc.perform(post("/products/add").contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isUnauthorized());
        mvc.perform(put(PATH).header("Authorization", "Bearer incorrect")
            .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isUnauthorized());
        mvc.perform(delete(PATH).header("Authorization", "Bearer synthetic-fixture-token-not-a-secret-123", "Bearer other"))
            .andExpect(status().isUnauthorized());
        UPSTREAM.verify(0, anyRequestedFor(anyUrl()));
    }

    @Test void rejectsInvalidNumericInputAndMismatchedIdWithoutUpstream() throws Exception {
        mvc.perform(get("/products/0")).andExpect(status().isBadRequest());
        mvc.perform(put(PATH).header("Authorization", "Bearer synthetic-fixture-token-not-a-secret-123")
            .contentType(MediaType.APPLICATION_JSON).content("{\"id\":41}")).andExpect(status().isBadRequest());
        mvc.perform(post("/products/add").header("Authorization", "Bearer synthetic-fixture-token-not-a-secret-123")
            .contentType(MediaType.APPLICATION_JSON).content("{\"price\":-1}")).andExpect(status().isBadRequest());
        UPSTREAM.verify(0, anyRequestedFor(anyUrl()));
    }

    @Test void inconsistentResponseIdentityIsRejectedAndCredentialNotForwarded() throws Exception {
        UPSTREAM.stubFor(com.github.tomakehurst.wiremock.client.WireMock.put(urlEqualTo(PATH))
            .willReturn(okJson("{\"id\":43}")));
        mvc.perform(put(PATH).header("Authorization", "Bearer synthetic-fixture-token-not-a-secret-123")
            .contentType(MediaType.APPLICATION_JSON).content("{\"id\":42}"))
            .andExpect(status().isBadGateway()).andExpect(jsonPath("$.mutationOutcome").value("UNKNOWN"));
        UPSTREAM.verify(1, putRequestedFor(urlEqualTo(PATH)).withoutHeader("Authorization"));
    }

    @Test void readRejectsMismatchedUpstreamIdWithoutMutationFlag() throws Exception {
        UPSTREAM.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo(PATH))
            .willReturn(okJson("{\"id\":43}")));
        mvc.perform(get(PATH)).andExpect(status().isBadGateway())
            .andExpect(jsonPath("$.mutationOutcome").doesNotExist());
        UPSTREAM.verify(1, getRequestedFor(urlEqualTo(PATH)));
    }

    @Test void rejectsDuplicateUpstreamProductIds() throws Exception {
        UPSTREAM.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo("/products"))
            .willReturn(okJson("{\"products\":[{\"id\":42},{\"id\":42}]}")));
        mvc.perform(get("/products")).andExpect(status().isBadGateway())
            .andExpect(jsonPath("$.mutationOutcome").doesNotExist());
        UPSTREAM.verify(1, getRequestedFor(urlEqualTo("/products")));
    }

    @Test void rejectsImpossibleUpstreamNumericValues() throws Exception {
        for (String payload : new String[]{
                "{\"id\":42,\"price\":-1}", "{\"id\":42,\"stock\":-1}",
                "{\"id\":42,\"discountPercentage\":101}", "{\"id\":42,\"rating\":-1}"}) {
            UPSTREAM.resetAll();
            UPSTREAM.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo(PATH))
                .willReturn(okJson(payload)));
            mvc.perform(get(PATH)).andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.mutationOutcome").doesNotExist());
            UPSTREAM.verify(1, getRequestedFor(urlEqualTo(PATH)));
        }
    }

    @Test void impossibleMutationResultRemainsUnknownAndIsNotRetried() throws Exception {
        UPSTREAM.stubFor(com.github.tomakehurst.wiremock.client.WireMock.put(urlEqualTo(PATH))
            .willReturn(okJson("{\"id\":42,\"stock\":-1}")));
        mvc.perform(put(PATH).header("Authorization", "Bearer synthetic-fixture-token-not-a-secret-123")
            .contentType(MediaType.APPLICATION_JSON).content("{\"id\":42}"))
            .andExpect(status().isBadGateway()).andExpect(jsonPath("$.mutationOutcome").value("UNKNOWN"));
        UPSTREAM.verify(1, putRequestedFor(urlEqualTo(PATH)).withoutHeader("Authorization"));
    }
}
