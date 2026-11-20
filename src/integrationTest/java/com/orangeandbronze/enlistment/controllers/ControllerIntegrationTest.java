package com.orangeandbronze.enlistment.controllers;

import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;

import static com.orangeandbronze.enlistment.domain.TestUtils.REQUEST_TIMEOUT_SECONDS;

/** Shared Spring and PostgreSQL setup for controller integration tests. */
@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
@AutoConfigureMockMvc
@SpringBootTest(properties = "spring.liquibase.enabled=false")
abstract class ControllerIntegrationTest {

    private static final String TEST = "test";

    @Container
    private static final PostgreSQLContainer<?> container = new PostgreSQLContainer<>("postgres:14")
            .withDatabaseName(TEST).withUsername(TEST).withPassword(TEST);

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", container::getJdbcUrl);
        registry.add("spring.datasource.username", container::getUsername);
        registry.add("spring.datasource.password", container::getPassword);
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "create");
    }

    @FunctionalInterface
    interface ConcurrentRequest {
        void run(int index) throws Exception;
    }

    static void runConcurrently(int requestCount, ConcurrentRequest request) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(requestCount);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> requests = new ArrayList<>();
        try {
            for (int i = 0; i < requestCount; i++) {
                int index = i;
                requests.add(executor.submit(() -> {
                    start.await();
                    request.run(index);
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> result : requests) {
                result.get(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            }
        } finally {
            executor.shutdownNow();
        }
    }
}
