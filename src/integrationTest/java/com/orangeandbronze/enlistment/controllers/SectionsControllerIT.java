package com.orangeandbronze.enlistment.controllers;

import com.orangeandbronze.enlistment.domain.*;
import com.orangeandbronze.enlistment.repositories.RoomRepository;
import org.aopalliance.intercept.MethodInterceptor;
import org.junit.jupiter.api.*;

import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.IntConsumer;
import java.util.stream.IntStream;

import static com.orangeandbronze.enlistment.domain.Days.MTH;
import static com.orangeandbronze.enlistment.domain.TestUtils.*;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.hamcrest.Matchers.containsString;
import org.springframework.test.web.servlet.*;
import org.springframework.aop.framework.Advised;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

class SectionsControllerIT extends ControllerIntegrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;
 
    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private RoomRepository roomRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void showSections_rendersInstructorName() throws Exception {
        // Given a section assigned to a named instructor
        final int instructorNumber = 50;
        givenSubject("NamedSubject");
        givenRoom("NamedRoom", DEFAULT_ROOM_CAPACITY);
        givenFaculty(instructorNumber, "Alice", "Anderson");
        jdbcTemplate.update(
                "INSERT INTO section (section_id, number_of_students, days, start_time, end_time, room_name, subject_subject_id, instructor_faculty_number) " +
                        "VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                "NAMEDSECTION", 0, MTH.ordinal(), TIME_0830, TIME_1000,
                "NamedRoom", "NamedSubject", instructorNumber);
        jdbcTemplate.update("INSERT INTO room_sections (room_name, sections_section_id) VALUES (?, ?)",
                "NamedRoom", "NAMEDSECTION");

        // When the administrator views the sections page
        mockMvc.perform(get("/sections").param("id", "1"))
                // Then the instructor's name is rendered
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Alice")))
                .andExpect(content().string(containsString("Anderson")));
    }

    @Test
    void createSection_save_to_db() throws Exception {
        // Given a subject, a room, an instructor numbered zero (a valid number), and an admin session
        final int instructorNumber = 0;
        givenSubject(DEFAULT_SUBJECT_ID);
        givenRoom(DEFAULT_ROOM_NAME, DEFAULT_ROOM_CAPACITY);
        givenFaculty(instructorNumber, "Alice", "Anderson");
        Admin admin = mock(Admin.class);

        // When the admin creates a section with a valid schedule and that instructor
        createSectionRequest(admin, DEFAULT_SECTION_ID, DEFAULT_SUBJECT_ID, MTH,
                TIME_0830, TIME_1000, DEFAULT_ROOM_NAME, instructorNumber)
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("sections"))
                .andExpect(flash().attribute("sectionSuccessMessage", "Successfully created new section " + DEFAULT_SECTION_ID));

        // Then the section has the requested details, instructor, and is linked to its room
        assertSectionDetails(DEFAULT_SECTION_ID, DEFAULT_SUBJECT_ID, MTH, TIME_0830, TIME_1000,
                DEFAULT_ROOM_NAME, instructorNumber);
        assertRoomHasSections(DEFAULT_ROOM_NAME, DEFAULT_SECTION_ID);
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT version FROM room WHERE name = ?", Integer.class, DEFAULT_ROOM_NAME));
    }

    @Test
    void createSection_reports_error_when_optimistic_lock_retries_run_out() throws Exception {
        givenSubject(DEFAULT_SUBJECT_ID);
        givenRoom(DEFAULT_ROOM_NAME, DEFAULT_ROOM_CAPACITY);
        givenFaculty(DEFAULT_FACULTY_NUMBER, "Alice", "Anderson");
        Admin admin = mock(Admin.class);

        TransactionTemplate competingUpdate = new TransactionTemplate(transactionManager);
        competingUpdate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        MethodInterceptor bumpVersionAfterRead = invocation -> {
            Object result = invocation.proceed();
            if (invocation.getMethod().getName().equals("findById")
                    && DEFAULT_ROOM_NAME.equals(invocation.getArguments()[0])) {
                // Commit the version bump after the read so Hibernate holds a stale room version.
                competingUpdate.executeWithoutResult(status -> {
                    // Fail quickly if the room lookup holds a lock that blocks the update.
                    jdbcTemplate.execute("SET LOCAL lock_timeout = '2s'");
                    assertEquals(1, jdbcTemplate.update(
                            "UPDATE room SET version = version + 1 WHERE name = ?", DEFAULT_ROOM_NAME));
                });
            }
            return result;
        };

        // Hook the real repository so the POST still exercises Spring's retry and transaction advice.
        Advised repositoryProxy = (Advised) roomRepository;
        repositoryProxy.addAdvice(0, bumpVersionAfterRead);
        try {
            // One POST hits the same forced conflict on every attempt.
            createSectionRequest(admin, DEFAULT_SECTION_ID, DEFAULT_SUBJECT_ID, MTH,
                    TIME_0830, TIME_1000, DEFAULT_ROOM_NAME, DEFAULT_FACULTY_NUMBER)
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("sections"))
                    .andExpect(flash().attributeCount(1))
                    .andExpect(flash().attribute("sectionExceptionMessage",
                            "The room schedule changed during your request. Please try again."));
        } finally {
            repositoryProxy.removeAdvice(bumpVersionAfterRead);
        }

        // A commit-time conflict must roll back both the section and its room link.
        assertSectionAbsent(DEFAULT_SECTION_ID);
    }

    @Test
    void createSection_overlaps_schedule() throws Exception {
        // Given a section occupying the room from 08:30 to 10:00 on MTH
        final String conflictingSectionId = "ConflictingSection";
        givenSubject(DEFAULT_SUBJECT_ID);
        givenRoom(DEFAULT_ROOM_NAME, DEFAULT_ROOM_CAPACITY);
        givenFaculty(DEFAULT_FACULTY_NUMBER, "Alice", "Anderson");
        givenExistingSection();
        Admin admin = mock(Admin.class);
        int countBefore = sectionCount();

        // When the admin requests an overlapping section in the same room
        createSectionRequest(admin, conflictingSectionId, DEFAULT_SUBJECT_ID, MTH,
                TIME_0900, LocalTime.of(10, 30), DEFAULT_ROOM_NAME, DEFAULT_FACULTY_NUMBER)
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("sections"))
                .andExpect(flash().attributeExists("sectionExceptionMessage"));

        // Then the conflicting section is absent and the section count is unchanged
        assertAll(
                () -> assertSectionAbsent(conflictingSectionId),
                () -> assertSectionCount(countBefore)
        );
    }

    @Test
    void createSection_overlaps_instructor_schedule_in_different_room() throws Exception {
        // Given an instructor already teaching MTH 08:30-10:00 in the default room,
        // and a second, empty room (so the room rule can't be what fires)
        final String conflictingSectionId = "InstructorConflict";
        final String otherRoom = "OtherRoom";
        givenSubject(DEFAULT_SUBJECT_ID);
        givenRoom(DEFAULT_ROOM_NAME, DEFAULT_ROOM_CAPACITY);
        givenRoom(otherRoom, DEFAULT_ROOM_CAPACITY);
        givenFaculty(DEFAULT_FACULTY_NUMBER, "Alice", "Anderson");
        givenExistingSection();
        Admin admin = mock(Admin.class);
        int countBefore = sectionCount();

        // When the admin requests an overlapping section for the same instructor in the other room
        createSectionRequest(admin, conflictingSectionId, DEFAULT_SUBJECT_ID, MTH,
                TIME_0900, LocalTime.of(10, 30), otherRoom, DEFAULT_FACULTY_NUMBER)
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("sections"))
                .andExpect(flash().attribute("sectionExceptionMessage",
                        containsString("Faculty# " + DEFAULT_FACULTY_NUMBER)));

        // Then no section row or room link is created, and the section count is unchanged
        assertAll(
                () -> assertSectionAbsent(conflictingSectionId),
                () -> assertSectionCount(countBefore)
        );
    }

    @Test
    void createSection_concurrently_same_room_overlapping_schedule() throws Exception {
        // Given a subject, an instructor and a room available to several section requests
        final int numberOfRequests = 5;
        givenSubject(DEFAULT_SUBJECT_ID);
        givenRoom(DEFAULT_ROOM_NAME, DEFAULT_ROOM_CAPACITY);
        givenFaculty(DEFAULT_FACULTY_NUMBER, "Alice", "Anderson");
        Admin admin = mock(Admin.class);

        // When different section IDs request the same schedule in the same room concurrently
        whenSectionsCreatedConcurrently(numberOfRequests, i -> {
            try {
                createSectionRequest(admin, "SEC" + i, DEFAULT_SUBJECT_ID, MTH,
                        TIME_0830, TIME_1000, DEFAULT_ROOM_NAME, DEFAULT_FACULTY_NUMBER);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });

        // Then the room contains exactly one section and one association
        assertRoomSectionCount(DEFAULT_ROOM_NAME, 1);
    }

    @Test
    void createSection_concurrently_same_id() throws Exception {
        // Given distinct subject and room pairs for requests sharing one section ID
        final String duplicateId = "DUPLICATEID";
        final int numberOfRequests = 5;
        givenSubjectAndRoomPairs(numberOfRequests);
        givenFaculty(DEFAULT_FACULTY_NUMBER, "Alice", "Anderson");
        Admin admin = mock(Admin.class);

        // When each pair requests the same section ID concurrently
        whenSectionsCreatedConcurrently(numberOfRequests, i -> {
            try {
                createSectionRequest(admin, duplicateId, "SUBJ" + i, MTH,
                        TIME_0830, TIME_1000, "ROOM" + i, DEFAULT_FACULTY_NUMBER);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });

        // Then one complete request supplies the saved section and its room association
        assertSectionCreatedFromOneRequest(duplicateId);
    }

    @Test
    void createSection_concurrently_same_room_non_overlapping_schedule() throws Exception {
        // Given one room, an instructor and adjacent schedules with distinct section IDs
        givenSubject(DEFAULT_SUBJECT_ID);
        givenRoom(DEFAULT_ROOM_NAME, DEFAULT_ROOM_CAPACITY);
        givenFaculty(DEFAULT_FACULTY_NUMBER, "Alice", "Anderson");
        Admin admin = mock(Admin.class);
        LocalTime[][] slots = {
                {TIME_0830, TIME_1000},
                {TIME_1000, LocalTime.of(11, 30)},
                {LocalTime.of(11, 30), LocalTime.of(13, 0)}
        };
        String[] sectionIds = IntStream.range(0, slots.length)
                .mapToObj(i -> "NONOVERLAP" + i).toArray(String[]::new);

        // When all non-overlapping sections are created in the room concurrently
        whenSectionsCreatedConcurrently(slots.length, i -> {
            try {
                createSectionRequest(admin, sectionIds[i], DEFAULT_SUBJECT_ID, MTH,
                        slots[i][0], slots[i][1], DEFAULT_ROOM_NAME, DEFAULT_FACULTY_NUMBER);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });

        // Then every requested section is stored and linked to the room
        assertRoomHasSections(DEFAULT_ROOM_NAME, sectionIds);
    }

    @Test
    void createSection_concurrently_different_room_same_instructor_overlapping_schedule() throws Exception {
        // Given multiple rooms, one instructor, and distinct section IDs with overlapping schedules
        final int numberOfRequests = 5;
        givenSubject(DEFAULT_SUBJECT_ID);
        for (int i = 0; i < numberOfRequests; i++) {
            givenRoom("ROOM" + i, DEFAULT_ROOM_CAPACITY);
        }
        givenFaculty(DEFAULT_FACULTY_NUMBER, "Alice", "Anderson");
        Admin admin = mock(Admin.class);
        int countBefore = sectionCount();

        // When overlapping sections are created for the instructor across different rooms concurrently
        whenSectionsCreatedConcurrently(numberOfRequests, i -> {
            try {
                createSectionRequest(admin, "SEC" + i, DEFAULT_SUBJECT_ID, MTH,
                        TIME_0830, TIME_1000, "ROOM" + i, DEFAULT_FACULTY_NUMBER);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });

        // Then exactly one section is saved to the database
        assertSectionCount(countBefore + 1);
    }

    @Test
    void createSection_concurrently_different_room_same_instructor_non_overlapping_schedule() throws Exception {
        // Given multiple rooms, one instructor, and adjacent schedules with distinct section IDs
        givenSubject(DEFAULT_SUBJECT_ID);
        givenFaculty(DEFAULT_FACULTY_NUMBER, "Alice", "Anderson");
        Admin admin = mock(Admin.class);

        LocalTime[][] slots = {
                {TIME_0830, TIME_1000},
                {TIME_1000, LocalTime.of(11, 30)},
                {LocalTime.of(11, 30), LocalTime.of(13, 0)}
        };
        int numberOfRequests = slots.length;

        for (int i = 0; i < numberOfRequests; i++) {
            givenRoom("ROOM" + i, DEFAULT_ROOM_CAPACITY);
        }
        int countBefore = sectionCount();

        // When all non-overlapping sections are created for the instructor across different rooms concurrently
        whenSectionsCreatedConcurrently(numberOfRequests, i -> {
            try {
                createSectionRequest(admin, "SEC" + i, DEFAULT_SUBJECT_ID, MTH,
                        slots[i][0], slots[i][1], "ROOM" + i, DEFAULT_FACULTY_NUMBER);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });

        // Then every requested section is saved to the database
        assertSectionCount(countBefore + numberOfRequests);
    }

    @Test
    void createSection_concurrently_same_room_and_same_instructor_overlapping_schedule() throws Exception {
        // Given one room, one instructor, and distinct section IDs with overlapping schedules
        final int numberOfRequests = 5;
        givenSubject(DEFAULT_SUBJECT_ID);
        givenRoom(DEFAULT_ROOM_NAME, DEFAULT_ROOM_CAPACITY);
        givenFaculty(DEFAULT_FACULTY_NUMBER, "Alice", "Anderson");
        Admin admin = mock(Admin.class);
        int countBefore = sectionCount();

        // When overlapping sections are created for the same room and instructor concurrently
        whenSectionsCreatedConcurrently(numberOfRequests, i -> {
            try {
                createSectionRequest(admin, "SEC" + i, DEFAULT_SUBJECT_ID, MTH,
                        TIME_0830, TIME_1000, DEFAULT_ROOM_NAME, DEFAULT_FACULTY_NUMBER);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });

        // Then every thread finishes and exactly one section is saved to the database
        assertSectionCount(countBefore + 1);
    }

    /** Inserts a subject needed by the section creation requests. */
    private void givenSubject(String subjectId) {
        jdbcTemplate.update("INSERT INTO subject (subject_id) VALUES (?)", subjectId);
    }

    /** Inserts a room with the capacity required by the scenario. */
    private void givenRoom(String roomName, int capacity) {
        jdbcTemplate.update("INSERT INTO room (name, capacity) VALUES (?, ?)", roomName, capacity);
    }

    /** Inserts a faculty member who can be chosen as an instructor. */
    private void givenFaculty(int facultyNumber, String firstname, String lastname) {
        jdbcTemplate.update("INSERT INTO faculty (faculty_number, firstname, lastname, version) VALUES (?, ?, ?, 0)",
                facultyNumber, firstname, lastname);
    }

    /** Creates subject and room pairs with matching suffixes to identify the winning request. */
    private void givenSubjectAndRoomPairs(int count) {
        for (int i = 0; i < count; i++) {
            givenSubject("SUBJ" + i);
            givenRoom("ROOM" + i, DEFAULT_ROOM_CAPACITY);
        }
    }

    /** Seeds the default section and its room association; the subject, room and default faculty must already exist. */
    private void givenExistingSection() {
        jdbcTemplate.update(
                "INSERT INTO section (section_id, number_of_students, days, start_time, end_time, room_name, subject_subject_id, instructor_faculty_number)" +
                        " VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                DEFAULT_SECTION_ID, 0, MTH.ordinal(), TIME_0830, TIME_1000,
                DEFAULT_ROOM_NAME, DEFAULT_SUBJECT_ID, DEFAULT_FACULTY_NUMBER);
        jdbcTemplate.update("INSERT INTO room_sections (room_name, sections_section_id) VALUES (?, ?)",
                DEFAULT_ROOM_NAME, DEFAULT_SECTION_ID);
    }

    /** Sends a section creation request with an admin session, leaving response assertions to the caller. */
    private ResultActions createSectionRequest(Admin admin, String sectionId, String subjectId, Days days,
                                               LocalTime start, LocalTime end, String roomName,
                                               int facultyNumber) throws Exception {
        return mockMvc.perform(post("/sections")
                .sessionAttr("admin", admin)
                .param("sectionId", sectionId)
                .param("subjectId", subjectId)
                .param("days", days.name())
                .param("start", start.toString())
                .param("end", end.toString())
                .param("roomName", roomName)
                .param("facultyNumber", String.valueOf(facultyNumber)));
    }

    /** Checks the saved section's fields, including its instructor, and its association with the expected room. */
    private void assertSectionDetails(String sectionId, String subjectId, Days days,
                                      LocalTime start, LocalTime end, String roomName,
                                      int facultyNumber) {
        assertAll(
                () -> {
                    int count = jdbcTemplate.queryForObject(
                            "SELECT COUNT(*) FROM section WHERE section_id = ? AND subject_subject_id = ? " +
                                    "AND days = ? AND start_time = ? AND end_time = ? AND room_name = ? " +
                                    "AND instructor_faculty_number = ?",
                            Integer.class, sectionId, subjectId, days.ordinal(), start, end, roomName, facultyNumber);
                    assertEquals(1, count,
                            "section table row does not exist with expected values");
                },
                () -> {
                    int count = jdbcTemplate.queryForObject(
                            "SELECT COUNT(*) FROM room_sections WHERE room_name = ? AND sections_section_id = ?",
                            Integer.class, roomName, sectionId);
                    assertEquals(1, count, "room_sections link does not exist");
                }
        );
    }

    /** Checks both room relationships contain exactly the expected section IDs, regardless of order. */
    private void assertRoomHasSections(String roomName, String... sectionIds) {
        List<String> expected = Arrays.stream(sectionIds).sorted().toList();
        assertAll(
                () -> assertEquals(expected, jdbcTemplate.queryForList(
                        "SELECT section_id FROM section WHERE room_name = ? ORDER BY section_id", String.class, roomName),
                        "all valid non-overlapping sections should be saved"),
                () -> assertEquals(expected, jdbcTemplate.queryForList(
                        "SELECT sections_section_id FROM room_sections WHERE room_name = ? ORDER BY sections_section_id",
                        String.class, roomName), "room_sections must link all created sections")
        );
    }

    /** Checks both room relationship counts when the winning section ID is unknown. */
    private void assertRoomSectionCount(String roomName, int expected) {
        assertAll(
                () -> assertEquals(expected, jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM section WHERE room_name = ?", Integer.class, roomName),
                        "room should only have 1 section saved"),
                () -> assertEquals(expected, jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM room_sections WHERE room_name = ?", Integer.class, roomName),
                        "room_sections should only have 1 link")
        );
    }

    /** Checks that neither a section record nor a room association exists for the rejected ID. */
    private void assertSectionAbsent(String sectionId) {
        assertAll(
                () -> assertEquals(0, jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM section WHERE section_id = ?", Integer.class, sectionId),
                        "conflicting section was unexpectedly saved to section table"),
                () -> assertEquals(0, jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM room_sections WHERE sections_section_id = ?", Integer.class, sectionId),
                        "conflicting section was unexpectedly linked in room_sections")
        );
    }

    /** Includes seeded sections so tests can compare totals before and after a rejected request. */
    private int sectionCount() {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM section", Integer.class);
    }

    /** Checks that a rejected request leaves the total number of sections unchanged. */
    private void assertSectionCount(int expected) {
        assertEquals(expected, sectionCount(), "section table count should remain unchanged");
    }

    /** Checks one saved section and room link, with its subject and room belonging to the same request. */
    private void assertSectionCreatedFromOneRequest(String sectionId) {
        assertAll(
                () -> assertEquals(1, jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM section WHERE section_id = ?", Integer.class, sectionId),
                        "only one section should exist for the ID"),
                () -> {
                    Map<String, Object> row = jdbcTemplate.queryForMap(
                            "SELECT subject_subject_id, room_name FROM section WHERE section_id = ?", sectionId);
                    String subjectId = (String) row.get("subject_subject_id");
                    String roomName = (String) row.get("room_name");
                    assertEquals(subjectId.replace("SUBJ", ""), roomName.replace("ROOM", ""),
                            "data must belong to one request (no mixed fields)");
                },
                () -> assertEquals(1, jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM room_sections WHERE sections_section_id = ?", Integer.class, sectionId),
                        "only one room_sections link should exist for the ID")
        );
    }

    /** Starts section requests together and waits for completion; worker exceptions are ignored. */
    private void whenSectionsCreatedConcurrently(int threadCount, IntConsumer action) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(threadCount);
        CountDownLatch latch = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < threadCount; i++) {
                final int index = i;
                futures.add(pool.submit(() -> {
                    latch.await();
                    action.accept(index);
                    return null;
                }));
            }
            latch.countDown();
            for (Future<?> f : futures) {
                
                    f.get(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        
            }
        } finally {
            pool.shutdownNow();
        }
    }

}
