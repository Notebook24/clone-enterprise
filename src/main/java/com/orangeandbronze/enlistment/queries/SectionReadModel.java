package com.orangeandbronze.enlistment.queries;

import com.orangeandbronze.enlistment.domain.Days;
import com.orangeandbronze.enlistment.domain.Period;
import com.orangeandbronze.enlistment.domain.Schedule;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.time.LocalTime;
import java.util.List;

@Repository
public class SectionReadModel {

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
        String sql = """
                SELECT s.section_id, s.subject_subject_id, s.days, s.start_time, s.end_time,
                       s.room_name, f.firstname, f.lastname
                FROM student_sections ss
                JOIN section s ON s.section_id = ss.sections_section_id
                JOIN faculty f ON f.faculty_number = s.instructor_faculty_number
                WHERE ss.student_student_number = ?
                ORDER BY s.section_id
                """;
        return jdbcTemplate.query(sql, ROW_MAPPER, studentNumber);
    }

    public List<SectionRow> findAvailableSections(int studentNumber) {
        String sql = """
                SELECT s.section_id, s.subject_subject_id, s.days, s.start_time, s.end_time,
                       s.room_name, f.firstname, f.lastname
                FROM section s
                JOIN faculty f ON f.faculty_number = s.instructor_faculty_number
                WHERE NOT EXISTS (
                    SELECT 1
                    FROM student_sections ss
                    WHERE ss.student_student_number = ?
                      AND ss.sections_section_id = s.section_id
                )
                ORDER BY s.section_id
                """;
        return jdbcTemplate.query(sql, ROW_MAPPER, studentNumber);
    }
}