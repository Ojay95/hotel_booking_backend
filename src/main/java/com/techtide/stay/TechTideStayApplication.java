package com.techtide.stay;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** Entry point of the TechTide Stay backend. */
@SpringBootApplication
public class TechTideStayApplication {
    /**
     * Boots the Spring application.
     *
     * @param args command-line arguments passed through to Spring Boot
     */
    public static void main(String[] args) {
        SpringApplication.run(TechTideStayApplication.class, args);
    }
}
