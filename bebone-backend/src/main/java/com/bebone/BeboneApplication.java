package com.bebone;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class BeboneApplication {
    public static void main(String[] args) {
        SpringApplication.run(BeboneApplication.class, args);
    }
}
