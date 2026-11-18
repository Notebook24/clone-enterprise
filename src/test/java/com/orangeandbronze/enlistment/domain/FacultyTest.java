package com.orangeandbronze.enlistment.domain;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class FacultyTest {

    @ParameterizedTest(name = "facultyNumber {0} should be rejected")
    @ValueSource(ints = {-1, -1000, Integer.MIN_VALUE})
    void reject_negative_faculty_number(int facultyNumber) {
        // Given a negative faculty number
        // When a faculty is created with it
        // Then an exception is thrown
        assertThrows(IllegalArgumentException.class, () -> new Faculty(facultyNumber));
    }

    @ParameterizedTest(name = "facultyNumber {0} should be accepted")
    @ValueSource(ints = {0, 1, Integer.MAX_VALUE})
    void accept_non_negative_faculty_number(int facultyNumber) {
        // Given a non-negative faculty number (zero is valid)
        // When a faculty is created with it
        Faculty faculty = new Faculty(facultyNumber);
        // Then the faculty keeps the number
        assertEquals(facultyNumber, faculty.getFacultyNumber());
    }
}