package com.orangeandbronze.enlistment.domain;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class FacultyTest {

    private static Stream<Arguments> blankNames() {
        return Stream.of(
                Arguments.of("", "Anderson"),
                Arguments.of("   ", "Anderson"),
                Arguments.of("Alice", ""),
                Arguments.of("Alice", "   ")
        );
    }

    @ParameterizedTest(name = "facultyNumber {0} should be rejected")
    @ValueSource(ints = {-1, -1000, Integer.MIN_VALUE})
    void reject_negative_faculty_number(int facultyNumber) {
        // Given a negative faculty number
        // When a faculty is created with it
        // Then an exception is thrown
        assertThrows(IllegalArgumentException.class,
                () -> new Faculty(facultyNumber, "Alice", "Anderson"));
    }

    @ParameterizedTest(name = "facultyNumber {0} should be accepted")
    @ValueSource(ints = {0, 1, Integer.MAX_VALUE})
    void accept_non_negative_faculty_number(int facultyNumber) {
        // Given a non-negative faculty number (zero is valid)
        // When a faculty is created with it
        Faculty faculty = new Faculty(facultyNumber, "Alice", "Anderson");
        // Then the faculty keeps the number
        assertEquals(facultyNumber, faculty.getFacultyNumber());
    }

    @ParameterizedTest(name = "firstname '{0}' and lastname '{1}' should be rejected")
    @MethodSource("blankNames")
    void reject_blank_faculty_names(String firstname, String lastname) {
        // Given a blank first or last name
        // When a faculty is created with it
        // Then an exception is thrown
        assertThrows(IllegalArgumentException.class,
                () -> new Faculty(1, firstname, lastname));
    }

    @Test
    void accept_non_blank_faculty_names() {
        // Given a faculty member with non-blank names
        Faculty faculty = new Faculty(1, "Alice", "Anderson");

        // Then the names are retained
        assertEquals("Alice", faculty.getFirstname());
        assertEquals("Anderson", faculty.getLastname());
    }
}
