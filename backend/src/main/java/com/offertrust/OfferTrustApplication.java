package com.offertrust;

import com.offertrust.config.DatabaseUrlResolver;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@ConfigurationPropertiesScan
@EnableScheduling
public class OfferTrustApplication {
    public static void main(String[] args) {
        DatabaseUrlResolver.applyFromEnvironment(System.getenv("DATABASE_URL"));
        SpringApplication.run(OfferTrustApplication.class, args);
    }
}
