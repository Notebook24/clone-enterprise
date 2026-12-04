package com.orangeandbronze.enlistment.controllers;

import com.orangeandbronze.enlistment.domain.*;
import com.orangeandbronze.enlistment.repositories.FacultyRow;
import com.orangeandbronze.enlistment.repositories.RoomRepository;
import com.orangeandbronze.enlistment.repositories.SectionRepository;
import com.orangeandbronze.enlistment.repositories.RoomRow;
import org.aopalliance.intercept.MethodInterceptor;
import org.aopalliance.intercept.MethodInvocation;
import org.junit.jupiter.api.*;

import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;
import java.util.regex.Pattern;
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
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.MatcherAssert.assertThat;
import org.springframework.test.web.servlet.*;
import org.springframework.aop.framework.Advised;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

class SectionsControllerIT extends ControllerIntegrationTest {

    private static final int NAMED_INSTRUCTOR_NUMBER = 50;
    private static final int VALID_INSTRUCTOR_NUMBER_ZERO = 0;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private RoomRepository roomRepository;

    @Autowired
    private SectionRepository sectionRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void show_sections_page_lists_subjects_rooms_instructors_and_sections() throws Exception {
        String html = mockMvc.perform(get("/sections").param("id", "1"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString().replaceAll("\\s+", " ");

        assertThat(html, containsString("Logged in as <span>Richard</span> <span>Webber</span>, Admin ID#<span>1</span>"));

        String subjects = html.substring(html.indexOf("id=\"subjects\""), html.indexOf("id=\"rooms\""));
        List<String> subjectIds = List.of("PE1", "Psych101", "Econ101", "BA101", "ES1", "Com1", "Math1", "Math2", "Stat1");
        List<String> radios = Pattern.compile("<input\\b[^>]*>").matcher(subjects)
                .results().map(result -> result.group()).toList();
        assertEquals(subjectIds.size(), radios.size());
        for (String subjectId : subjectIds) {
            assertEquals(1, radios.stream().filter(radio -> radio.contains("name=\"subjectId\"")
                    && radio.contains("type=\"radio\"") && radio.contains(" id=\"" + subjectId + "\"")
                    && radio.contains("value=\"" + subjectId + "\"")).count(), subjectId);
        }

        assertThat(tableRows(html, "id=\"rooms\""), containsInAnyOrder(
                "AS204|10", "AS105|10", "FC103|10", "ENG302|10", "Stat213|10",
                "BA313|10", "Econ123|10", "Psych217|10", "Gym|10", "SmallRoom|1"));
        assertThat(tableRows(html, "id=\"instructors\""), containsInAnyOrder(
                "1|Alice|Anderson", "2|Bob|Brown", "3|Carol|Clark", "4|David|Davis", "5|Eva|Evans"));
        assertThat(tableRows(html, "id=\"sections\""), containsInAnyOrder(
                "ABC|Math1|MTH 08:30 - 10:00|AS204|Alice Anderson",
                "DEF|Math2|TF 10:00 - 11:30|AS105|Carol Clark",
                "GHI|Com1|WS 11:30 - 13:00|FC103|Eva Evans",
                "JKL|ES1|MTH 13:00 - 14:30|ENG302|Carol Clark",
                "MNO|Stat1|TF 14:30 - 16:00|Stat213|David Davis",
                "PQR|BA101|WS 16:00 - 17:30|BA313|Bob Brown",
                "STU|Econ101|MTH 08:30 - 10:00|Econ123|Bob Brown",
                "VWX|Psych101|TF 10:00 - 11:30|Psych217|David Davis",
                "YZA|PE1|WS 11:30 - 13:00|Gym|Alice Anderson"));
    }

    private static List<String> tableRows(String html, String region) {
        int start = html.indexOf(region);
        String table = html.substring(start, html.indexOf("</table>", start));
        Pattern cell = Pattern.compile("<td\\b[^>]*>([^<]+)</td>");
        return Pattern.compile("<tr>(.*?)</tr>").matcher(table).results()
                .map(row -> cell.matcher(row.group(1)).results()
                        .map(value -> value.group(1)).collect(java.util.stream.Collectors.joining("|")))
                .filter(row -> !row.isEmpty()).toList();
    }

    @Test
    void show_sections_renders_instructor_name() throws Exception {
        // Given a section assigned to a named instructor
        givenSubject("NamedSubject");
        givenRoom("NamedRoom", DEFAULT_ROOM_CAPACITY);
        givenFaculty(NAMED_INSTRUCTOR_NUMBER);
        givenExistingSection("NAMEDSECTION", "NamedSubject", "NamedRoom",
                MTH, TIME_0830, TIME_1000, NAMED_INSTRUCTOR_NUMBER);

        // When the administrator views the sections page
        mockMvc.perform(get("/sections").param("id", "1"))
                // Then the instructor's name is rendered
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(DEFAULT_FACULTY_FIRSTNAME)))
                .andExpect(content().string(containsString(DEFAULT_FACULTY_LASTNAME)));
    }

    @Test
    void show_sections_orders_form_options_by_id() throws Exception {
        givenFaculty(0);
        Map<String, Object> model = mockMvc.perform(get("/sections").param("id", "1"))
                .andExpect(status().isOk()).andReturn().getModelAndView().getModel();

        List<?> rooms = (List<?>) model.get("rooms");
        List<?> instructors = (List<?>) model.get("instructors");
        assertAll(
                () -> assertEquals(jdbcTemplate.queryForList("SELECT subject_id FROM subject ORDER BY subject_id", String.class),
                        model.get("subjects")),
                () -> assertEquals(jdbcTemplate.queryForList("SELECT name FROM room ORDER BY name", String.class),
                        rooms.stream().map(RoomRow.class::cast).map(RoomRow::name).toList()),
                () -> assertEquals(List.of(0, 1, 2, 3, 4, 5),
                        instructors.stream().map(FacultyRow.class::cast).map(FacultyRow::facultyNumber).toList()));
    }

    @Test
    void createSection_redirect_renders_saved_section_and_flash_with_same_admin_session() throws Exception {
        MockHttpSession session = new MockHttpSession();
        mockMvc.perform(get("/sections").session(session).param("id", "1"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/sections").session(session)
                        .param("sectionId", "REDIRECTSECTION")
                        .param("subjectId", "Math1")
                        .param("days", "MTH")
                        .param("start", "10:00")
                        .param("end", "11:30")
                        .param("roomName", "AS204")
                        .param("facultyNumber", "1"))
                .andExpect(redirectedUrl("sections"));

        String html = mockMvc.perform(get("/sections").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Successfully created new section REDIRECTSECTION")))
                .andReturn().getResponse().getContentAsString().replaceAll("\\s+", " ");
        assertThat(html, containsString("Logged in as <span>Richard</span> <span>Webber</span>, Admin ID#<span>1</span>"));
        assertThat(tableRows(html, "id=\"sections\""),
                hasItem("REDIRECTSECTION|Math1|MTH 10:00 - 11:30|AS204|Alice Anderson"));
    }

    @Test
    void createSection_save_to_db() throws Exception {
        // Given a subject, a room, an instructor numbered zero (a valid number), and an admin session
        givenSubject(DEFAULT_SUBJECT_ID);
        givenRoom(DEFAULT_ROOM_NAME, DEFAULT_ROOM_CAPACITY);
        givenFaculty(VALID_INSTRUCTOR_NUMBER_ZERO);
        Admin admin = mock(Admin.class);

        // When the admin creates a section with a valid schedule and that instructor
        createSectionRequest(admin, DEFAULT_SECTION_ID, DEFAULT_SUBJECT_ID, MTH,
                TIME_0830, TIME_1000, DEFAULT_ROOM_NAME, VALID_INSTRUCTOR_NUMBER_ZERO)
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("sections"))
                .andExpect(flash().attribute("sectionSuccessMessage", "Successfully created new section " + DEFAULT_SECTION_ID));

        // Then the section has the requested details, instructor, and is linked to its room
        assertSectionDetails(DEFAULT_SECTION_ID, DEFAULT_SUBJECT_ID, MTH, TIME_0830, TIME_1000,
                DEFAULT_ROOM_NAME, VALID_INSTRUCTOR_NUMBER_ZERO);
        assertRoomHasSections(DEFAULT_ROOM_NAME, DEFAULT_SECTION_ID);
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT version FROM room WHERE name = ?", Integer.class, DEFAULT_ROOM_NAME));
    }

    @Test
    void createSection_reports_error_when_optimistic_lock_retries_run_out() throws Exception {
        // Given a subject, room, faculty, and interceptor forcing optimistic lock conflict on every retry
        givenSubject(DEFAULT_SUBJECT_ID);
        givenRoom(DEFAULT_ROOM_NAME, DEFAULT_ROOM_CAPACITY);
        givenFaculty(DEFAULT_FACULTY_NUMBER);
        Admin admin = mock(Admin.class);

        // When the admin creates a section and all optimistic lock retries are exhausted
        afterDefaultRoomRead(
                () -> assertEquals(1, jdbcTemplate.update(
                        "UPDATE room SET version = version + 1 WHERE name = ?", DEFAULT_ROOM_NAME)),
                () -> createSectionRequest(admin, DEFAULT_SECTION_ID, DEFAULT_SUBJECT_ID, MTH,
                        TIME_0830, TIME_1000, DEFAULT_ROOM_NAME, DEFAULT_FACULTY_NUMBER)
                        // Then an error flash message is set, redirecting back to sections
                        .andExpect(status().is3xxRedirection())
                        .andExpect(redirectedUrl("sections"))
                        .andExpect(flash().attributeCount(1))
                        .andExpect(flash().attribute("sectionExceptionMessage",
                                "The room or instructor schedule changed during your request. Please try again."))
        );

        // A commit-time conflict must roll back both the section and its room link.
        assertSectionAbsent(DEFAULT_SECTION_ID);
    }

    @Test
    void createSection_succeeds_after_initial_optimistic_lock_failure() throws Exception {
        // Given a subject, room, faculty, and a competing update on the first attempt only
        givenSubject(DEFAULT_SUBJECT_ID);
        givenRoom(DEFAULT_ROOM_NAME, DEFAULT_ROOM_CAPACITY);
        givenFaculty(DEFAULT_FACULTY_NUMBER);
        Admin admin = mock(Admin.class);
        int countBefore = sectionCount();
        AtomicInteger attempts = new AtomicInteger(0);

        // When the admin creates a section whose first commit fails with an optimistic lock conflict
        afterDefaultRoomRead(
                () -> {
                    if (attempts.incrementAndGet() == 1) {
                        assertEquals(1, jdbcTemplate.update(
                                "UPDATE room SET version = version + 1 WHERE name = ?", DEFAULT_ROOM_NAME));
                    }
                },
                () -> createSectionRequest(admin, DEFAULT_SECTION_ID, DEFAULT_SUBJECT_ID, MTH,
                        TIME_0830, TIME_1000, DEFAULT_ROOM_NAME, DEFAULT_FACULTY_NUMBER)
                        // Then the retry succeeds and sets the success flash message
                        .andExpect(status().is3xxRedirection())
                        .andExpect(redirectedUrl("sections"))
                        .andExpect(flash().attribute("sectionSuccessMessage",
                                "Successfully created new section " + DEFAULT_SECTION_ID))
        );

        // And the section is saved once after retrying
        assertAll(
                () -> assertEquals(2, attempts.get(), "should retry once after initial optimistic lock failure"),
                () -> assertSectionCount(countBefore + 1),
                () -> assertSectionDetails(DEFAULT_SECTION_ID, DEFAULT_SUBJECT_ID, MTH,
                        TIME_0830, TIME_1000, DEFAULT_ROOM_NAME, DEFAULT_FACULTY_NUMBER)
        );
    }

    @Test
    void create_section_reloads_fresh_data_on_retry() throws Exception {
        // Given a subject, room, two instructors, and a competing section committed after attempt 1's domain checks pass
        final int competingFacultyNumber = DEFAULT_FACULTY_NUMBER + 1;
        givenSubject(DEFAULT_SUBJECT_ID);
        givenRoom(DEFAULT_ROOM_NAME, DEFAULT_ROOM_CAPACITY);
        givenFaculty(DEFAULT_FACULTY_NUMBER);
        givenFaculty(competingFacultyNumber);
        Admin admin = mock(Admin.class);
        int countBefore = sectionCount();
        AtomicInteger roomReads = new AtomicInteger(0);
        AtomicInteger saveCalls = new AtomicInteger(0);

        // When attempt 1 completes save and a competing transaction commits an overlapping section (09:00-10:30) and bumps room version
        afterDefaultRoomRead(
                roomReads::incrementAndGet,
                () -> afterSectionSave(
                        () -> {
                            if (saveCalls.incrementAndGet() == 1) {
                                givenExistingSection("CompetingSec", DEFAULT_SUBJECT_ID, DEFAULT_ROOM_NAME,
                                        MTH, TIME_0900, LocalTime.of(10, 30), competingFacultyNumber);
                                assertEquals(1, jdbcTemplate.update(
                                        "UPDATE room SET version = version + 1 WHERE name = ?", DEFAULT_ROOM_NAME));
                            }
                        },
                        () -> createSectionRequest(admin, DEFAULT_SECTION_ID, DEFAULT_SUBJECT_ID, MTH,
                                TIME_0830, TIME_1000, DEFAULT_ROOM_NAME, DEFAULT_FACULTY_NUMBER)
                                // Then attempt 2 reloads fresh room data and detects the newly committed 09:00-10:30 conflict
                                .andExpect(status().is3xxRedirection())
                                .andExpect(redirectedUrl("sections"))
                                .andExpect(flash().attribute("sectionExceptionMessage", containsString("09:00 - 10:30")))
                )
        );

        // And attempt 2 reloaded room before reaching save, leaving only the competing section in the DB
        assertAll(
                () -> assertEquals(2, roomReads.get(), "should reload room on attempt 2"),
                () -> assertEquals(1, saveCalls.get(), "attempt 2 should reject before saving"),
                () -> assertSectionAbsent(DEFAULT_SECTION_ID),
                () -> assertSectionCount(countBefore + 1)
        );
    }

    @Test
    void createSection_overlaps_schedule() throws Exception {
        // Given a section occupying the room from 08:30 to 10:00 on MTH
        final String conflictingSectionId = "ConflictingSection";
        givenSubject(DEFAULT_SUBJECT_ID);
        givenRoom(DEFAULT_ROOM_NAME, DEFAULT_ROOM_CAPACITY);
        givenFaculty(DEFAULT_FACULTY_NUMBER);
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
        givenFaculty(DEFAULT_FACULTY_NUMBER);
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
        givenFaculty(DEFAULT_FACULTY_NUMBER);
        Admin admin = mock(Admin.class);

        // When different section IDs request the same schedule in the same room concurrently
        runConcurrently(numberOfRequests, i ->
                createSectionRequest(admin, "SEC" + i, DEFAULT_SUBJECT_ID, MTH,
                        TIME_0830, TIME_1000, DEFAULT_ROOM_NAME, DEFAULT_FACULTY_NUMBER));

        // Then the room contains exactly one section and one association
        assertRoomSectionCount(DEFAULT_ROOM_NAME, 1);
    }

    @Test
    void createSection_concurrently_same_id() throws Exception {
        // Given distinct subject and room pairs for requests sharing one section ID
        final String duplicateId = "DUPLICATEID";
        final int numberOfRequests = 5;
        givenSubjectAndRoomPairs(numberOfRequests);
        givenFaculty(DEFAULT_FACULTY_NUMBER);
        Admin admin = mock(Admin.class);

        // When each pair requests the same section ID concurrently
        runConcurrently(numberOfRequests, i ->
                createSectionRequest(admin, duplicateId, "SUBJ" + i, MTH,
                        TIME_0830, TIME_1000, "ROOM" + i, DEFAULT_FACULTY_NUMBER));

        // Then one complete request supplies the saved section and its room association
        assertSectionCreatedFromOneRequest(duplicateId);
    }

    @Test
    void createSection_concurrently_same_room_non_overlapping_schedule() throws Exception {
        // Given one room, an instructor and adjacent schedules with distinct section IDs
        givenSubject(DEFAULT_SUBJECT_ID);
        givenRoom(DEFAULT_ROOM_NAME, DEFAULT_ROOM_CAPACITY);
        givenFaculty(DEFAULT_FACULTY_NUMBER);
        Admin admin = mock(Admin.class);
        LocalTime[][] slots = {
                {TIME_0830, TIME_1000},
                {TIME_1000, LocalTime.of(11, 30)},
                {LocalTime.of(11, 30), LocalTime.of(13, 0)}
        };
        String[] sectionIds = IntStream.range(0, slots.length)
                .mapToObj(i -> "NONOVERLAP" + i).toArray(String[]::new);

        // When all non-overlapping sections are created in the room concurrently
        runConcurrently(slots.length, i ->
                createSectionRequest(admin, sectionIds[i], DEFAULT_SUBJECT_ID, MTH,
                        slots[i][0], slots[i][1], DEFAULT_ROOM_NAME, DEFAULT_FACULTY_NUMBER));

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
        givenFaculty(DEFAULT_FACULTY_NUMBER);
        Admin admin = mock(Admin.class);
        int countBefore = sectionCount();

        // When overlapping sections are created for the instructor across different rooms concurrently
        runConcurrently(numberOfRequests, i ->
                createSectionRequest(admin, "SEC" + i, DEFAULT_SUBJECT_ID, MTH,
                        TIME_0830, TIME_1000, "ROOM" + i, DEFAULT_FACULTY_NUMBER));

        // Then exactly one section is saved to the database
        assertSectionCount(countBefore + 1);
    }

    @Test
    void createSection_concurrently_different_room_same_instructor_non_overlapping_schedule() throws Exception {
        // Given multiple rooms, one instructor, and adjacent schedules with distinct section IDs
        givenSubject(DEFAULT_SUBJECT_ID);
        givenFaculty(DEFAULT_FACULTY_NUMBER);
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
        runConcurrently(numberOfRequests, i ->
                createSectionRequest(admin, "SEC" + i, DEFAULT_SUBJECT_ID, MTH,
                        slots[i][0], slots[i][1], "ROOM" + i, DEFAULT_FACULTY_NUMBER));

        // Then every requested section is saved to the database
        assertSectionCount(countBefore + numberOfRequests);
    }

    @Test
    void createSection_concurrently_same_room_and_same_instructor_overlapping_schedule() throws Exception {
        // Given one room, one instructor, and distinct section IDs with overlapping schedules
        final int numberOfRequests = 5;
        givenSubject(DEFAULT_SUBJECT_ID);
        givenRoom(DEFAULT_ROOM_NAME, DEFAULT_ROOM_CAPACITY);
        givenFaculty(DEFAULT_FACULTY_NUMBER);
        Admin admin = mock(Admin.class);
        int countBefore = sectionCount();

        // When overlapping sections are created for the same room and instructor concurrently
        runConcurrently(numberOfRequests, i ->
                createSectionRequest(admin, "SEC" + i, DEFAULT_SUBJECT_ID, MTH,
                        TIME_0830, TIME_1000, DEFAULT_ROOM_NAME, DEFAULT_FACULTY_NUMBER));

        // Then every thread finishes and exactly one section is saved to the database
        assertSectionCount(countBefore + 1);
    }

    /** Creates subject and room pairs with matching suffixes to identify the winning request. */
    private void givenSubjectAndRoomPairs(int count) {
        for (int i = 0; i < count; i++) {
            givenSubject("SUBJ" + i);
            givenRoom("ROOM" + i, DEFAULT_ROOM_CAPACITY);
        }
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

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws Exception;
    }

    /** Runs a competing transaction callback right after reading the default room so Hibernate holds stale state on commit. */
    private void afterDefaultRoomRead(Runnable onRead, ThrowingRunnable action) throws Exception {
        afterRepositoryCall(roomRepository,
                invocation -> invocation.getMethod().getName().equals("findById")
                        && DEFAULT_ROOM_NAME.equals(invocation.getArguments()[0]),
                onRead, action);
    }

    /** Runs a competing transaction callback right after calling sectionRepository.save(). */
    private void afterSectionSave(Runnable onSave, ThrowingRunnable action) throws Exception {
        afterRepositoryCall(sectionRepository,
                invocation -> invocation.getMethod().getName().equals("save"),
                onSave, action);
    }

    private void afterRepositoryCall(Object repository, Predicate<MethodInvocation> match,
                                     Runnable onMatch, ThrowingRunnable action) throws Exception {
        TransactionTemplate competingUpdate = new TransactionTemplate(transactionManager);
        competingUpdate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        MethodInterceptor interceptor = invocation -> {
            Object result = invocation.proceed();
            if (match.test(invocation)) {
                competingUpdate.executeWithoutResult(status -> {
                    // Fail quickly if the current transaction holds a lock that blocks the competing update.
                    jdbcTemplate.execute("SET LOCAL lock_timeout = '2s'");
                    onMatch.run();
                });
            }
            return result;
        };

        // Hook the real repository so the POST still exercises Spring's retry and transaction advice.
        Advised repositoryProxy = (Advised) repository;
        repositoryProxy.addAdvice(0, interceptor);
        try {
            action.run();
        } finally {
            repositoryProxy.removeAdvice(interceptor);
        }
    }

}
