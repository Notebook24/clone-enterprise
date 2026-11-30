package com.orangeandbronze.enlistment.controllers;

import com.orangeandbronze.enlistment.domain.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;

import static com.orangeandbronze.enlistment.domain.Days.MTH;
import static com.orangeandbronze.enlistment.domain.TestUtils.*;

/** Shared Spring and PostgreSQL setup for controller integration tests. */
@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
@AutoConfigureMockMvc
@SpringBootTest(properties = "spring.liquibase.enabled=false")
public abstract class ControllerIntegrationTest {

    @Autowired
    protected JdbcTemplate jdbcTemplate;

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

    /** Inserts a faculty member who can be chosen as an instructor. */
    protected void givenFaculty(int facultyNumber, String firstname, String lastname) {
        jdbcTemplate.update(
                "INSERT INTO faculty (faculty_number, firstname, lastname, version) VALUES (?, ?, ?, 0)",
                facultyNumber, firstname, lastname);
    }

    /** Inserts a faculty member with default names. */
    protected void givenFaculty(int facultyNumber) {
        givenFaculty(facultyNumber, DEFAULT_FACULTY_FIRSTNAME, DEFAULT_FACULTY_LASTNAME);
    }

    /** Inserts a faculty member using a Faculty entity instance. */
    protected void givenFaculty(Faculty instructor) {
        givenFaculty(instructor.getFacultyNumber(), instructor.getFirstname(), instructor.getLastname());
    }

    /** Inserts a subject. */
    protected void givenSubject(String subjectId) {
        jdbcTemplate.update("INSERT INTO subject (subject_id) VALUES (?)", subjectId);
    }

    /** Inserts a room with the given capacity. */
    protected void givenRoom(String roomName, int capacity) {
        jdbcTemplate.update("INSERT INTO room (name, capacity) VALUES (?, ?)", roomName, capacity);
    }

    /** Seeds a section and its room association with specific parameters. */
    protected void givenExistingSection(String sectionId, String subjectId, String roomName,
                                        Days days, LocalTime start, LocalTime end, int facultyNumber) {
        jdbcTemplate.update(
                "INSERT INTO section (section_id, number_of_students, days, start_time, end_time, room_name, subject_subject_id, instructor_faculty_number)" +
                        " VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                sectionId, 0, days.ordinal(), start, end, roomName, subjectId, facultyNumber);
        jdbcTemplate.update(
                "INSERT INTO room_sections (room_name, sections_section_id) VALUES (?, ?)",
                roomName, sectionId);
    }

    /** Seeds the default section for the given instructor number. */
    protected void givenExistingSection(int facultyNumber) {
        givenExistingSection(DEFAULT_SECTION_ID, DEFAULT_SUBJECT_ID, DEFAULT_ROOM_NAME,
                MTH, TIME_0830, TIME_1000, facultyNumber);
    }

    /** Seeds the default section for the given Faculty object. */
    protected void givenExistingSection(Faculty instructor) {
        givenExistingSection(instructor.getFacultyNumber());
    }

    /** Seeds the default section with the default instructor. */
    protected void givenExistingSection() {
        givenExistingSection(DEFAULT_FACULTY_NUMBER);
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
