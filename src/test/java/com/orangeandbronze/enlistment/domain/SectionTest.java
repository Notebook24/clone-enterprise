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
        new Section("A", DEFAULT_SUBJECT, MTH830to10, newRoom("R1"), newFaculty(1));
        assertDoesNotThrow(() -> new Section("B", DEFAULT_SUBJECT, MTH830to10, newRoom("R2"), newFaculty(2)));
    }
}