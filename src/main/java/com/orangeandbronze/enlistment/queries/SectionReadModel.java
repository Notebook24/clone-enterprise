package com.orangeandbronze.enlistment.queries;

import com.orangeandbronze.enlistment.domain.Days;
import com.orangeandbronze.enlistment.domain.Period;
import com.orangeandbronze.enlistment.domain.Schedule;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

@Repository
public class SectionReadModel {

    private static final String SECTION_ROWS = """
            SELECT s.section_id, s.subject_subject_id, s.days, s.start_time, s.end_time,
                   s.room_name, f.firstname, f.lastname
            FROM section s
            JOIN faculty f ON f.faculty_number = s.instructor_faculty_number
            """;
    private static final String SECTION_ORDER = "ORDER BY s.section_id";

    private static final RowMapper<SectionRow> ROW_MAPPER = (rs, rowNum) -> {
        Days days = Days.values()[rs.getInt("days")];
        LocalTime startTime = rs.getObject("start_time", LocalTime.class);
        LocalTime endTime = rs.getObject("end_time", LocalTime.class);
        String schedule = new Schedule(days, new Period(startTime, endTime)).toString();

        return new SectionRow(
                rs.getString("section_id"),
                rs.getString("subject_subject_id"),
                schedule,
                rs.getString("room_name"),
                new SectionRow.InstructorRow(
                        rs.getString("firstname"),
                        rs.getString("lastname")
                )
        );
    };

    private final JdbcTemplate jdbcTemplate;

    public SectionReadModel(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<SectionRow> findEnlistedSections(int studentNumber) {
        String sql = SECTION_ROWS + """
                JOIN student_sections ss ON ss.sections_section_id = s.section_id
                WHERE ss.student_student_number = ?
                """ + SECTION_ORDER;
        return jdbcTemplate.query(sql, ROW_MAPPER, studentNumber);
    }

    public List<SectionRow> findAvailableSections(int studentNumber) {
        String sql = SECTION_ROWS + """
                WHERE NOT EXISTS (
                    SELECT 1
                    FROM student_sections ss
                    WHERE ss.student_student_number = ?
                      AND ss.sections_section_id = s.section_id
                )
                """ + SECTION_ORDER;
        return jdbcTemplate.query(sql, ROW_MAPPER, studentNumber);
    }

    public List<SectionRow> findAllSections() {
        return jdbcTemplate.query(SECTION_ROWS + SECTION_ORDER, ROW_MAPPER);
    }

    public List<String> findSubjectIds() {
        return jdbcTemplate.queryForList("SELECT subject_id FROM subject ORDER BY subject_id", String.class);
    }

    public List<RoomRow> findRooms() {
        return jdbcTemplate.query("SELECT name, capacity FROM room ORDER BY name",
                (rs, rowNum) -> new RoomRow(rs.getString("name"), rs.getInt("capacity")));
    }

    public List<FacultyRow> findInstructors() {
        return jdbcTemplate.query("SELECT faculty_number, firstname, lastname FROM faculty ORDER BY faculty_number",
                (rs, rowNum) -> new FacultyRow(rs.getInt("faculty_number"), rs.getString("firstname"),
                        rs.getString("lastname")));
    }

    public Optional<AdminRow> findAdminById(int id) {
        List<AdminRow> rows = jdbcTemplate.query("SELECT id, firstname, lastname FROM admin WHERE id = ?",
                (rs, rowNum) -> new AdminRow(rs.getInt("id"), rs.getString("firstname"), rs.getString("lastname")), id);
        return rows.stream().findFirst();
    }

    public record RoomRow(String name, int capacity) {}
    public record FacultyRow(int facultyNumber, String firstname, String lastname) {}
    public record AdminRow(int id, String firstname, String lastname) {}
}
