package com.aegiscapital;

import com.aegiscapital.service.TransactionService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;

/**
 * Aegis Capital Transaction Management System.
 *
 * <p>Entry point for the Spring Boot application. The {@link CommandLineRunner}
 * seeds two demo accounts on startup so the H2 console is pre-populated.</p>
 */
@SpringBootApplication
public class AegisCapitalApplication {

    private static final Logger log = LoggerFactory.getLogger(AegisCapitalApplication.class);
    public static void main(String[] args) {
        SpringApplication.run(AegisCapitalApplication.class, args);
    }

    /**
     * Seed demo data — runs once after the application context is fully started.
     */
    @Bean
    public CommandLineRunner seedDemoData(TransactionService transactionService) {
        return args -> {
            log.info("=== Aegis Capital: Seeding demo accounts ===");

            var alice = transactionService.createAccount(
                    "ACC-000001", "Alice Johnson", new BigDecimal("10000.00"));
            var bob = transactionService.createAccount(
                    "ACC-000002", "Bob Smith",     new BigDecimal("5000.00"));

            transactionService.deposit(alice.getId(),
                    new BigDecimal("2500.00"), "Q1 bonus credit");

            transactionService.transfer(alice.getId(), bob.getId(),
                    new BigDecimal("1500.00"), "Rent payment");

            log.info("=== Demo data seeded. Alice id={}, Bob id={} ===",
                     alice.getId(), bob.getId());
        };
    }
}
