package com.productapi.feignclients;

import feign.Logger;
import feign.Retryer;
import org.springframework.context.annotation.Bean;

// Registered only in the named Feign client's child context.
public class ProductFeignConfiguration {
    @Bean Retryer productRetryer() {
        return Retryer.NEVER_RETRY;
    }

    @Bean Logger.Level productLoggerLevel() {
        return Logger.Level.NONE;
    }
}
