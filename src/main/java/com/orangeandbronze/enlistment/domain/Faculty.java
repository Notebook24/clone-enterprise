package com.orangeandbronze.enlistment.domain;

import jakarta.persistence.*;

import static org.apache.commons.lang3.Validate.isTrue;
import java.util.*;
import static org.apache.commons.lang3.Validate.notNull;

@Entity
public class Faculty {
    @Id
    private final int facultyNumber;

    @OneToMany(mappedBy = "instructor")
    private final Collection<Section> sections = new HashSet<>();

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

    void checkForScheduleConflict(Section newSection) {
        notNull(newSection, "newSection can't be null");
        for (Section curr : sections) {
            try {
                curr.checkForScheduleConflict(newSection);
            } catch (ScheduleConflictException e) {
                throw new ScheduleConflictException(
                        "Instructor " + this + " already teaches section " + curr
                                + " at a conflicting schedule: " + e.getMessage());
            }
        }
    }

    void addSection(Section newSection) {
        checkForScheduleConflict(newSection);
        sections.add(newSection);
    }

    // For JPA only. Do not call!
    private Faculty() {
        facultyNumber = -1;
    }
}