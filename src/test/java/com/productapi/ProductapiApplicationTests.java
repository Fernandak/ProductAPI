package com.productapi;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = "productapi.base-url=http://127.0.0.1:1/")
class ProductapiApplicationTests {

	@Test
	void contextLoads() {
	}

}
