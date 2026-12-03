package com.orangeandbronze.enlistment.queries;

import com.orangeandbronze.enlistment.controllers.ControllerIntegrationTest;
import com.orangeandbronze.enlistment.domain.Days;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@TestPropertySource(properties = "spring.jpa.properties.hibernate.hbm2ddl.import_files=")
class SectionReadModelIT extends ControllerIntegrationTest {

    @Autowired
    private SectionReadModel readModel;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void enlisted_and_available_sections_are_disjoint_and_ordered_by_section_id() {
        seedStudent(10);
        seedSection("SEC_C", "Com1", Days.WS, LocalTime.of(11, 30), LocalTime.of(13, 0), "FC103", 3, "Carol", "Clark");
        seedSection("SEC_A", "Math1", Days.MTH, LocalTime.of(8, 30), LocalTime.of(10, 0), "AS204", 1, "Alice", "Anderson");
        seedSection("SEC_B", "Math2", Days.TF, LocalTime.of(10, 0), LocalTime.of(11, 30), "AS105", 2, "Bob", "Brown");
        enlist(10, "SEC_B");

        List<SectionRow> enlisted = readModel.findEnlistedSections(10);
        List<SectionRow> available = readModel.findAvailableSections(10);

        assertEquals(List.of("SEC_B"), enlisted.stream().map(SectionRow::sectionId).toList());
        assertEquals(List.of("SEC_A", "SEC_C"), available.stream().map(SectionRow::sectionId).toList());
        assertEquals("TF 10:00 - 11:30", enlisted.get(0).schedule());
        assertEquals("MTH 08:30 - 10:00", available.get(0).schedule());
        assertEquals("WS 11:30 - 13:00", available.get(1).schedule());
    }

    @Test
    void student_with_no_enlistments_sees_every_section_as_available() {
        seedStudent(10);
        seedSection("SEC_A", "Math1", Days.MTH, LocalTime.of(8, 30), LocalTime.of(10, 0), "AS204", 1, "Alice", "Anderson");
        seedSection("SEC_B", "Math2", Days.TF, LocalTime.of(10, 0), LocalTime.of(11, 30), "AS105", 2, "Bob", "Brown");

        assertTrue(readModel.findEnlistedSections(10).isEmpty());
        assertEquals(List.of("SEC_A", "SEC_B"),
                readModel.findAvailableSections(10).stream().map(SectionRow::sectionId).toList());
    }

    @Test
    void section_enlisted_by_another_student_is_still_available() {
        seedStudent(10);
        seedStudent(20);
        seedSection("SEC_A", "Math1", Days.MTH, LocalTime.of(8, 30), LocalTime.of(10, 0), "AS204", 1, "Alice", "Anderson");
        enlist(20, "SEC_A");

        assertTrue(readModel.findEnlistedSections(10).isEmpty());
        assertEquals(List.of("SEC_A"),
                readModel.findAvailableSections(10).stream().map(SectionRow::sectionId).toList());
    }

    @Test
    void catalogue_lists_are_ordered_by_id_and_include_enlisted_sections() {
        seedStudent(10);
        seedSection("SEC_B", "Math2", Days.TF, LocalTime.of(10, 0), LocalTime.of(11, 30), "FC103", 2, "Bob", "Brown");
        seedSection("SEC_A", "Math1", Days.MTH, LocalTime.of(8, 30), LocalTime.of(10, 0), "AS204", 1, "Alice", "Anderson");
        enlist(10, "SEC_B");

        assertEquals(List.of("Math1", "Math2"), readModel.findSubjectIds());
        assertEquals(List.of(new SectionReadModel.RoomRow("AS204", 10), new SectionReadModel.RoomRow("FC103", 10)),
                readModel.findRooms());
        assertEquals(List.of(new SectionReadModel.FacultyRow(1, "Alice", "Anderson"),
                new SectionReadModel.FacultyRow(2, "Bob", "Brown")), readModel.findInstructors());
        assertEquals(List.of("SEC_A", "SEC_B"), readModel.findAllSections().stream().map(SectionRow::sectionId).toList());
    }

    private void seedStudent(int studentNumber) {
        jdbcTemplate.update("INSERT INTO student (student_number, firstname, lastname) VALUES (?, 'First', 'Last')",
                studentNumber);
    }

    private void seedSection(String sectionId, String subjectId, Days days, LocalTime start, LocalTime end,
                             String roomName, int facultyNumber, String firstName, String lastName) {
        jdbcTemplate.update("INSERT INTO room (name, capacity, version) VALUES (?, 10, 0)", roomName);
        jdbcTemplate.update("INSERT INTO subject (subject_id) VALUES (?)", subjectId);
        jdbcTemplate.update("INSERT INTO faculty (faculty_number, firstname, lastname, version) VALUES (?, ?, ?, 0)",
                facultyNumber, firstName, lastName);
        jdbcTemplate.update(
                "INSERT INTO section (section_id, number_of_students, days, start_time, end_time, room_name, subject_subject_id, instructor_faculty_number, version) " +
                        "VALUES (?, 0, ?, ?, ?, ?, ?, ?, 0)",
                sectionId, days.ordinal(), start, end, roomName, subjectId, facultyNumber);
    }

    private void enlist(int studentNumber, String sectionId) {
        jdbcTemplate.update("INSERT INTO student_sections (student_student_number, sections_section_id) VALUES (?, ?)",
                studentNumber, sectionId);
    }
}
