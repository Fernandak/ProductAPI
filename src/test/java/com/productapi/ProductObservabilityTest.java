package com.productapi;

import com.github.tomakehurst.wiremock.WireMockServer;
import io.micrometer.core.instrument.MeterRegistry;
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
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"management.tracing.sampling.probability=1.0",
    "productapi.write-token=synthetic-fixture-token-not-a-secret-123"})
@AutoConfigureMockMvc
class ProductObservabilityTest {
    private static final WireMockServer UPSTREAM = new WireMockServer(options().dynamicPort().bindAddress("127.0.0.1"));
    static { UPSTREAM.start(); }
    @DynamicPropertySource static void local(DynamicPropertyRegistry registry) {
        registry.add("productapi.base-url", UPSTREAM::baseUrl);
    }
    @Autowired MockMvc mvc;
    @Autowired MeterRegistry meters;
    @BeforeEach void reset() { UPSTREAM.resetAll(); }
    @AfterAll static void stop() { UPSTREAM.stop(); }

    @Test void propagatesW3cTraceWithoutCredentialsOrBaggage() throws Exception {
        String traceId = "11111111111111111111111111111111";
        UPSTREAM.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo("/products/42"))
            .willReturn(okJson("{\"id\":42}")));
        mvc.perform(get("/products/42").header("traceparent", "00-"+traceId+"-2222222222222222-01")
            .header("baggage", "private=synthetic").header("Authorization", "Bearer synthetic"))
            .andExpect(status().isOk());
        UPSTREAM.verify(1, getRequestedFor(urlEqualTo("/products/42"))
            .withHeader("traceparent", matching("00-"+traceId+"-[0-9a-f]{16}-01"))
            .withoutHeader("Authorization").withoutHeader("baggage"));
    }

    @Test void boundedFailureMetricsDistinguishAmbiguousMutationFromRead() throws Exception {
        double readBefore=count("false"), writeBefore=count("true");
        UPSTREAM.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo("/products/42"))
            .willReturn(aResponse().withStatus(500)));
        UPSTREAM.stubFor(com.github.tomakehurst.wiremock.client.WireMock.put(urlEqualTo("/products/42"))
            .willReturn(aResponse().withStatus(500)));
        mvc.perform(get("/products/42")).andExpect(status().isBadGateway());
        mvc.perform(put("/products/42").header("Authorization","Bearer synthetic-fixture-token-not-a-secret-123")
            .contentType(MediaType.APPLICATION_JSON).content("{\"id\":42}"))
            .andExpect(status().isBadGateway()).andExpect(jsonPath("$.mutationOutcome").value("UNKNOWN"));
        assertEquals(readBefore+1,count("false"));
        assertEquals(writeBefore+1,count("true"));
        assertTrue(meters.find("product.upstream.failures").counters().stream()
            .allMatch(c -> c.getId().getTags().size()==2));
    }
    @Test void managementEndpointsAreNotPublishedByDefault() throws Exception {
        for (String endpoint : new String[]{"health","metrics","env","beans"})
            mvc.perform(get("/actuator/"+endpoint)).andExpect(status().isNotFound());
        UPSTREAM.verify(0, anyRequestedFor(anyUrl()));
    }
    private double count(String unknown) {
        var c=meters.find("product.upstream.failures").tags("status","502","mutation_outcome_unknown",unknown).counter();
        return c==null?0:c.count();
    }
}
