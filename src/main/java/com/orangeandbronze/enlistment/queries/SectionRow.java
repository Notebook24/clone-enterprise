package com.orangeandbronze.enlistment.queries;

public record SectionRow(
        String sectionId,
        String subject,
        String schedule,
        String room,
        InstructorRow instructor
) {
    public record InstructorRow(String firstname, String lastname) {}
}