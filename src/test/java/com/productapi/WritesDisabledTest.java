package com.productapi;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"productapi.base-url=http://127.0.0.1:1/", "productapi.write-token="})
@AutoConfigureMockMvc
class WritesDisabledTest {
    @Autowired MockMvc mvc;
    @Test void missingConfigurationFailsClosedBeforeUpstream() throws Exception {
        mvc.perform(delete("/products/42").header("Authorization", "Bearer synthetic"))
            .andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.detail").value("Product writes are disabled"));
    }
}
