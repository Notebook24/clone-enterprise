package com.orangeandbronze.enlistment.domain;

import jakarta.persistence.*;

import static org.apache.commons.lang3.Validate.isTrue;

@Entity
public class Faculty {
    @Id
    private final int facultyNumber;

    Faculty(int facultyNumber) {
        isTrue(facultyNumber >= 0,
                "facultyNumber can't be negative, was: " + facultyNumber);
        this.facultyNumber = facultyNumber;
    }

    public int getFacultyNumber() {
        return facultyNumber;
    }

    @Override
    public String toString() {
        return "Faculty# " + facultyNumber;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;

        Faculty faculty = (Faculty) o;

        return facultyNumber == faculty.facultyNumber;
    }

    @Override
    public int hashCode() {
        return facultyNumber;
    }

    // For JPA only. Do not call!
    private Faculty() {
        facultyNumber = -1;
    }
}