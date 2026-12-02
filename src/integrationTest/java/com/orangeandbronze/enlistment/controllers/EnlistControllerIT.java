package com.orangeandbronze.enlistment.controllers;

import com.orangeandbronze.enlistment.domain.*;
import com.orangeandbronze.enlistment.repositories.*;

import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.*;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.*;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.LocalTime;
import java.util.*;
import javax.sql.DataSource;

import static com.orangeandbronze.enlistment.controllers.UserAction.*;
import static com.orangeandbronze.enlistment.domain.TestUtils.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@TestPropertySource(properties = "spring.jpa.properties.hibernate.hbm2ddl.import_files=")
class EnlistControllerIT extends ControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private StudentRepository studentRepository;

    @Autowired
    private DataSource dataSource;

    private static final int NUMBER_OF_STUDENTS = 5;

    @Test
    void enlist_student_in_section() throws Exception {
        // Given a student and a section with available capacity
        Student student = givenStudent(DEFAULT_STUDENT_NUMBER);
        givenSectionWithCapacity(DEFAULT_ROOM_CAPACITY);

        // When the student enlists in the section
        enlistRequest(student, DEFAULT_SECTION_ID, ENLIST)
                .andExpect(status().is3xxRedirection());

        // Then the student is enrolled and the section records one student
        assertStudentEnrollment(DEFAULT_STUDENT_NUMBER, DEFAULT_SECTION_ID, 1);
        assertSectionEnrollment(DEFAULT_SECTION_ID, 1);
    }

    @Test
    void cancel_student_in_section() throws Exception {
        // Given a student enrolled in a section
        givenSectionWithCapacity(DEFAULT_ROOM_CAPACITY);
        Student student = givenStudentEnlistedIn(DEFAULT_SECTION_ID);

        // When the student cancels enrollment
        enlistRequest(student, DEFAULT_SECTION_ID, CANCEL)
                .andExpect(status().is3xxRedirection());

        // Then the enrollment is removed and the section is empty
        assertStudentEnrollment(DEFAULT_STUDENT_NUMBER, DEFAULT_SECTION_ID, 0);
        assertSectionEnrollment(DEFAULT_SECTION_ID, 0);
    }

    @Test
    void enlist_concurrently_same_section_not_enough_capacity() throws Exception {
        // Given several students competing for a section with one available place
        List<Student> students = givenStudents();
        givenSectionWithCapacity(1);

        // When all students enlist concurrently
        whenStudentsEnlistConcurrently(DEFAULT_SECTION_ID, students);

        // Then only one student is enrolled
        assertSectionEnrollment(DEFAULT_SECTION_ID, 1);
    }

    @Test
    void enlist_concurrently_same_section_enough_capacity() throws Exception {
        // Given a section with enough capacity for every student
        List<Student> students = givenStudents();
        givenSectionWithCapacity(NUMBER_OF_STUDENTS);

        // When all students enlist concurrently
        whenStudentsEnlistConcurrently(DEFAULT_SECTION_ID, students);

        // Then every student is enrolled
        assertSectionEnrollment(DEFAULT_SECTION_ID, NUMBER_OF_STUDENTS);
    }

    @Test
    void enlist_when_section_lock_times_out_shows_message_not_error_page() throws Exception {
        // Given a section whose row is locked by another connection
        Student student = givenStudent(DEFAULT_STUDENT_NUMBER);
        givenSectionWithCapacity(DEFAULT_ROOM_CAPACITY);

        try (Connection blocker = dataSource.getConnection()) {
            blocker.setAutoCommit(false);
            try (PreparedStatement lock = blocker.prepareStatement(
                    "SELECT 1 FROM section WHERE section_id = ? FOR UPDATE")) {
                lock.setString(1, DEFAULT_SECTION_ID);
                lock.execute();
            }

            try {
                // When the student enlists and the lock cannot be acquired within the timeout
                // Then the student is redirected with a readable message, not a 500 page
                assertTimeoutPreemptively(java.time.Duration.ofSeconds(10), ()
                        -> enlistRequest(student, DEFAULT_SECTION_ID, ENLIST)
                                .andExpect(status().is3xxRedirection())
                                .andExpect(flash().attribute("enlistmentExceptionMessage", "The section is busy. Please try again.")));
            } finally {
                blocker.rollback();
            }
        }

        // And nothing was enrolled
        assertSectionEnrollment(DEFAULT_SECTION_ID, 0);
    }

    @Test
    void show_enlist_page_lists_enlisted_and_available_sections() throws Exception {
        // Given a student enlisted in one section, plus two other sections
        givenSection("SEC1", "Math1", Days.MTH, TIME_0830, TIME_1000, "AS204", 1, "Alice", "Anderson");
        givenSection("SEC2", "Math2", Days.TF, TIME_0900, TIME_1000, "AS105", 2, "Bob", "Brown");
        givenSection("SEC3", "Com1", Days.WS, TIME_0830, TIME_1000, "FC103", 3, "Carol", "Clark");
        Student student = givenStudentEnlistedIn("SEC1");

        // When requesting GET /enlist
        String html = mockMvc.perform(get("/enlist").sessionAttr("student", student))
                .andExpect(status().isOk())
                .andExpect(view().name("enlist"))
                .andReturn().getResponse().getContentAsString();

        // Then #enlisted_table and #available_table render the expected rows
        Map<String, List<String>> enlistedRows = extractTableRows(html, "enlisted_table");
        Map<String, List<String>> availableRows = extractTableRows(html, "available_table");

        assertAll(
                () -> assertEquals(Set.of("SEC1"), enlistedRows.keySet()),
                () -> assertEquals(List.of("SEC1", "Math1", "MTH 08:30 - 10:00", "AS204", "Alice Anderson"),
                        enlistedRows.get("SEC1")),
                () -> assertEquals(Set.of("SEC2", "SEC3"), availableRows.keySet()),
                () -> assertEquals(List.of("SEC2", "Math2", "TF 09:00 - 10:00", "AS105", "Bob Brown"),
                        availableRows.get("SEC2")),
                () -> assertEquals(List.of("SEC3", "Com1", "WS 08:30 - 10:00", "FC103", "Carol Clark"),
                        availableRows.get("SEC3"))
        );
    }

    /**
     * Inserts a student and loads it for use as the session student.
     */
    private Student givenStudent(int studentNumber) {
        jdbcTemplate.update("INSERT INTO student (student_number, firstname, lastname) VALUES (?, ?, ?)",
                studentNumber, "firstname", "lastname");
        return studentRepository.findById(studentNumber).orElseThrow();
    }

    /**
     * Inserts the students used in concurrent tests and loads them before any
     * requests start.
     */
    private List<Student> givenStudents() {
        final int firstStudentNumber = 11;
        final int lastStudentNumber = firstStudentNumber + NUMBER_OF_STUDENTS - 1;
        List<Object[]> batchArgs = new ArrayList<>();
        for (int studentNumber = firstStudentNumber; studentNumber <= lastStudentNumber; studentNumber++) {
            batchArgs.add(new Object[]{studentNumber, "firstname", "lastname"});
        }
        jdbcTemplate.batchUpdate("INSERT INTO student(student_number, firstname, lastname) VALUES (?, ?, ?)", batchArgs);

        List<Student> students = new ArrayList<>();
        for (int studentNumber = firstStudentNumber; studentNumber <= lastStudentNumber; studentNumber++) {
            students.add(studentRepository.findById(studentNumber).orElseThrow());
        }
        return students;
    }

    /**
     * Creates an empty default section with its subject, instructor and a room
     * of the given capacity.
     */
    private void givenSectionWithCapacity(int capacity) {
        final String roomName = "roomName";
        givenRoom(roomName, capacity);
        givenSubject(DEFAULT_SUBJECT_ID);
        givenFaculty(DEFAULT_FACULTY_NUMBER);
        givenExistingSection(DEFAULT_SECTION_ID, DEFAULT_SUBJECT_ID, roomName,
                Days.MTH, TIME_0900, TIME_1000, DEFAULT_FACULTY_NUMBER);
    }

    /**
     * Seeds one enrollment and its stored count in an existing section, then
     * loads the session student.
     */
    private Student givenStudentEnlistedIn(String sectionId) {
        givenStudent(DEFAULT_STUDENT_NUMBER);
        jdbcTemplate.update("UPDATE section SET number_of_students = ? WHERE section_id = ?",
                1, sectionId);
        jdbcTemplate.update(
                "INSERT INTO student_sections (student_student_number, sections_section_id) VALUES (?, ?)",
                DEFAULT_STUDENT_NUMBER, sectionId);
        return studentRepository.findById(DEFAULT_STUDENT_NUMBER).orElseThrow();
    }

    /**
     * Sends an enlist or cancel request with the student in session, leaving
     * response assertions to the caller.
     */
    private ResultActions enlistRequest(Student student, String sectionId, UserAction action) throws Exception {
        return mockMvc.perform(post("/enlist").sessionAttr("student", student)
                .param("sectionId", sectionId).param("userAction", action.name()));
    }

    /**
     * Checks both enrollment links and the section's stored count against the
     * expected total.
     */
    private void assertSectionEnrollment(String sectionId, int expected) {
        assertAll(
                () -> {
                    int associationCount = jdbcTemplate.queryForObject(
                            "SELECT COUNT(*) FROM student_sections WHERE sections_section_id = ?", Integer.class, sectionId);
                    assertEquals(expected, associationCount, "student_sections wrong count");
                },
                () -> {
                    int storedCount = jdbcTemplate.queryForObject(
                            "SELECT number_of_students FROM section WHERE section_id = ?", Integer.class, sectionId);
                    assertEquals(expected, storedCount, "section.number_of_students wrong count");
                }
        );
    }

    /**
     * Checks the number of enrollment rows for the specified student and
     * section.
     */
    private void assertStudentEnrollment(int studentNumber, String sectionId, int expected) {
        int associationCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM student_sections WHERE student_student_number = ? AND sections_section_id = ?",
                Integer.class, studentNumber, sectionId);
        assertEquals(expected, associationCount,
                "student_sections wrong count");
    }

    private void whenStudentsEnlistConcurrently(String sectionId, List<Student> students) throws Exception {
        runConcurrently(students.size(), i -> enlistRequest(students.get(i), sectionId, ENLIST));
    }

    private void givenSection(String sectionId, String subjectId, Days days, LocalTime start, LocalTime end,
            String roomName, int facultyNumber, String firstName, String lastName) {
        jdbcTemplate.update("INSERT INTO room (name, capacity, version) VALUES (?, ?, 0)", roomName, DEFAULT_ROOM_CAPACITY);
        jdbcTemplate.update("INSERT INTO subject (subject_id) VALUES (?)", subjectId);
        jdbcTemplate.update("INSERT INTO faculty (faculty_number, firstname, lastname, version) VALUES (?, ?, ?, 0)",
                facultyNumber, firstName, lastName);
        jdbcTemplate.update(
                "INSERT INTO section (section_id, number_of_students, days, start_time, end_time, room_name, subject_subject_id, instructor_faculty_number, version) "
                + "VALUES (?, 0, ?, ?, ?, ?, ?, ?, 0)",
                sectionId, days.ordinal(), start, end, roomName, subjectId, facultyNumber);
    }

    private Map<String, List<String>> extractTableRows(String html, String tableId) {
        String tableRegex = "<table[^>]*id=\"" + tableId + "\"[^>]*>(.*?)</table>";
        var tableMatcher = java.util.regex.Pattern.compile(tableRegex, java.util.regex.Pattern.DOTALL).matcher(html);
        assertTrue(tableMatcher.find(), "Table not found: " + tableId);

        Map<String, List<String>> rows = new LinkedHashMap<>();
        var rowMatcher = java.util.regex.Pattern.compile("<tr[^>]*id=\"([^\"]+)\"[^>]*>(.*?)</tr>",
                java.util.regex.Pattern.DOTALL).matcher(tableMatcher.group(1));
        var cellPattern = java.util.regex.Pattern.compile("<td>(.*?)</td>", java.util.regex.Pattern.DOTALL);

        while (rowMatcher.find()) {
            String rowId = rowMatcher.group(1);
            List<String> cells = new ArrayList<>();
            var cellMatcher = cellPattern.matcher(rowMatcher.group(2));
            while (cellMatcher.find() && cells.size() < 5) {
                cells.add(cellMatcher.group(1).trim());
            }
            rows.put(rowId, cells);
        }
        return rows;
    }

}
