package com.saco;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * SACO - SAMOGA Autonomous Cloud Orchestrator
 * Spring Boot control plane wrapping the SAMOGA core engine.
 *
 * Starts on port 8080. Frontend React console on port 3000.
 */
@SpringBootApplication
@EnableAsync
@EnableScheduling
public class SacoApplication {
    public static void main(String[] args) {
        SpringApplication.run(SacoApplication.class, args);
    }
}
