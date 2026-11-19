package com.orangeandbronze.enlistment.domain;

import org.junit.jupiter.api.*;

import static com.orangeandbronze.enlistment.domain.TestUtils.*;
import static org.junit.jupiter.api.Assertions.*;

class SectionTest {

    @Test
    void newSection_same_room_diff_sked() {
        Room room = newDefaultRoom();
        Section defaultSec = new SectionBuilder().schedule(MTH830to10).room(room).build();
        assertDoesNotThrow(() -> new SectionBuilder("B").schedule(TF10to1130).room(room).build());
    }

    @Test
    void newSection_same_room_same_sked() {
        Room room = newDefaultRoom();
        Section defaultSec = new SectionBuilder().schedule(MTH830to10).room(room).build();
        assertThrows(ScheduleConflictException.class, () -> new SectionBuilder("B").schedule(MTH830to10).room(room).build());
    }

    @Test
    void newSection_keeps_its_instructor() {
        // Given a faculty
        Faculty instructor = newFaculty(5, "Bob", "Brown");
        // When a section is created with that instructor
        Section section = new SectionBuilder().instructor(instructor).build();
        // Then the section's instructor is that faculty
        assertSame(instructor, section.getInstructor());
    }

    @Test
    void newSection_null_instructor() {
        // Given no instructor
        // When a section is created without one
        // Then an exception is thrown
        assertThrows(NullPointerException.class,
                () -> new SectionBuilder().instructor(null).build());
    }

    @Test
    void same_instructor_overlapping_periods_rejected() {
        Faculty f = newDefaultFaculty();
        new Section("A", DEFAULT_SUBJECT, MTH830to10, newRoom("R1"), f);
        ScheduleConflictException e = assertThrows(ScheduleConflictException.class,
                () -> new Section("B", DEFAULT_SUBJECT, MTH830to10, newRoom("R2"), f));
        assertTrue(e.getMessage().contains(f.toString()));
    }

    @Test
    void same_instructor_back_to_back_allowed() {
        Faculty f = newDefaultFaculty();
        new Section("A", DEFAULT_SUBJECT, TF830to10, newRoom("R1"), f);
        assertDoesNotThrow(() -> new Section("B", DEFAULT_SUBJECT, TF10to1130, newRoom("R2"), f));
    }

    @Test
    void same_instructor_different_days_allowed() {
        Faculty f = newDefaultFaculty();
        new Section("A", DEFAULT_SUBJECT, MTH830to10, newRoom("R1"), f);
        assertDoesNotThrow(() -> new Section("B", DEFAULT_SUBJECT, TF830to10, newRoom("R2"), f));
    }

    @Test
    void different_instructors_same_schedule_different_rooms_allowed() {
        new Section("A", DEFAULT_SUBJECT, MTH830to10, newRoom("R1"), newFaculty(1, "First", "One"));
        assertDoesNotThrow(() -> new Section("B", DEFAULT_SUBJECT, MTH830to10, newRoom("R2"), newFaculty(2, "First", "Two")));
    }

    @Test
    void instructor_conflict_does_not_leave_section_in_room() {
        // Given an instructor teaching MTH 8:30-10:00 in R1, and an empty room R2
        Faculty instructor = newFaculty(1, "First", "One");
        Room room2 = newRoom("R2");
        new Section("A", DEFAULT_SUBJECT, MTH830to10, newRoom("R1"), instructor);

        // When a section at the same schedule for that instructor is rejected in R2
        assertThrows(ScheduleConflictException.class,
                () -> new Section("B", DEFAULT_SUBJECT, MTH830to10, room2, instructor));

        // Then R2 is untouched: another instructor can still use R2 at that schedule
        // (this would throw a room conflict if the rejected section "B" had been added to R2)
        assertDoesNotThrow(() ->
                new Section("C", DEFAULT_SUBJECT, MTH830to10, room2, newFaculty(2, "First", "Two")));
    }

    @Test
    void room_conflict_does_not_leave_section_with_instructor() {
        // Given a section occupying R1 at MTH 8:30-10:00, and a different instructor
        Room room1 = newRoom("R1");
        Faculty instructor = newFaculty(1, "First", "One");
        new Section("A", DEFAULT_SUBJECT, MTH830to10, room1, newFaculty(2, "First", "Two"));

        // When a section at the same schedule for the instructor is rejected in R1
        assertThrows(ScheduleConflictException.class,
                () -> new Section("B", DEFAULT_SUBJECT, MTH830to10, room1, instructor));

        // Then the instructor is untouched: they can still teach at that schedule in another room
        // (this would throw an instructor conflict if the rejected section "B" had been added to them)
        assertDoesNotThrow(() ->
                new Section("C", DEFAULT_SUBJECT, MTH830to10, newRoom("R2"), instructor));
    }
}