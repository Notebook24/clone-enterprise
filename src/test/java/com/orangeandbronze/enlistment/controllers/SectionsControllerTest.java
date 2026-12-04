package com.orangeandbronze.enlistment.controllers;

import com.orangeandbronze.enlistment.domain.DuplicateSectionException;
import com.orangeandbronze.enlistment.domain.EnlistmentException;
import com.orangeandbronze.enlistment.domain.Faculty;
import com.orangeandbronze.enlistment.domain.Room;
import com.orangeandbronze.enlistment.domain.Section;
import com.orangeandbronze.enlistment.queries.SectionReadModel;
import com.orangeandbronze.enlistment.queries.SectionRow;
import com.orangeandbronze.enlistment.repositories.AdminRepository;
import com.orangeandbronze.enlistment.repositories.AdminRow;
import com.orangeandbronze.enlistment.repositories.FacultyRepository;
import com.orangeandbronze.enlistment.repositories.FacultyRow;
import com.orangeandbronze.enlistment.repositories.RoomRepository;
import com.orangeandbronze.enlistment.repositories.RoomRow;
import com.orangeandbronze.enlistment.repositories.SectionRepository;
import com.orangeandbronze.enlistment.repositories.SubjectRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpMethod;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

import static com.orangeandbronze.enlistment.domain.Days.MTH;
import static com.orangeandbronze.enlistment.domain.TestUtils.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SectionsControllerTest {

    static final String START = TIME_0830.toString();
    static final String END = TIME_1000.toString();
    static final int UNKNOWN_FACULTY_NUMBER = 999;

    @Mock SubjectRepository subjectRepo;
    @Mock AdminRepository adminRepo;
    @Mock SectionReadModel sectionReadModel;
    @Mock RoomRepository roomRepo;
    @Mock SectionRepository sectionRepo;
    @Mock FacultyRepository facultyRepo;
    @Mock RedirectAttributes redirectAttrs;

    SectionsController controller;

    @BeforeEach
    void setUp() {
        controller = new SectionsController(subjectRepo, adminRepo, roomRepo, sectionRepo, facultyRepo, sectionReadModel);
    }

    @Test
    void showPage_uses_projections_for_all_page_attributes() {
        var model = new ExtendedModelMap();
        var admin = new AdminRow(1, "Richard", "Webber");
        var subjects = List.of("Math1");
        var rooms = List.of(new RoomRow("AS204", 10));
        var instructors = List.of(new FacultyRow(1, "Alice", "Anderson"));
        var sections = List.of(new SectionRow("ABC", "Math1", "MTH 08:30 - 10:00", "AS204",
                new SectionRow.InstructorRow("Alice", "Anderson")));
        when(adminRepo.findAdminRowById(1)).thenReturn(Optional.of(admin));
        when(subjectRepo.findSubjectIds()).thenReturn(subjects);
        when(roomRepo.findRoomRows()).thenReturn(rooms);
        when(facultyRepo.findInstructorRows()).thenReturn(instructors);
        when(sectionReadModel.findAllSections()).thenReturn(sections);

        controller.initAdmin(model, 1, HttpMethod.GET);
        assertEquals("sections", controller.showPage(model));

        assertAll(
                () -> assertEquals(admin, model.getAttribute("admin")),
                () -> assertEquals(subjects, model.getAttribute("subjects")),
                () -> assertEquals(rooms, model.getAttribute("rooms")),
                () -> assertEquals(instructors, model.getAttribute("instructors")),
                () -> assertEquals(sections, model.getAttribute("sections")));
        verify(adminRepo).findAdminRowById(1);
        verify(subjectRepo).findSubjectIds();
        verify(roomRepo).findRoomRows();
        verify(facultyRepo).findInstructorRows();
        verify(sectionReadModel).findAllSections();
        verifyNoMoreInteractions(adminRepo, subjectRepo, roomRepo, facultyRepo, sectionReadModel);
        verifyNoInteractions(sectionRepo);
    }

    @Test
    void initAdmin_switches_to_the_requested_admin_on_get() {
        var model = new ExtendedModelMap();
        model.addAttribute("admin", new AdminRow(1, "Richard", "Webber"));
        var admin = new AdminRow(2, "Miranda", "Bailey");
        when(adminRepo.findAdminRowById(2)).thenReturn(Optional.of(admin));

        controller.initAdmin(model, 2, HttpMethod.GET);

        assertSame(admin, model.getAttribute("admin"));
        verify(adminRepo).findAdminRowById(2);
        verifyNoMoreInteractions(adminRepo);
    }

    @Test
    void initAdmin_reuses_the_session_admin_without_an_id() {
        var model = new ExtendedModelMap();
        var admin = new AdminRow(1, "Richard", "Webber");
        model.addAttribute("admin", admin);

        controller.initAdmin(model, null, HttpMethod.GET);

        assertSame(admin, model.getAttribute("admin"));
        verifyNoInteractions(adminRepo, sectionReadModel);
    }

    /** Stubs the default faculty into the repository and returns it. */
    private Faculty givenDefaultFaculty() {
        Faculty faculty = newDefaultFaculty();
        when(facultyRepo.findByIdForceIncrement(DEFAULT_FACULTY_NUMBER)).thenReturn(Optional.of(faculty));
        return faculty;
    }

    @Test
    void createSection_save_new_section_to_repository() {
        // Given a subject, a room and a faculty that exist in their repositories
        Room room = newDefaultRoom();
        Faculty instructor = givenDefaultFaculty();
        when(subjectRepo.findById(DEFAULT_SUBJECT_ID)).thenReturn(Optional.of(DEFAULT_SUBJECT));
        when(roomRepo.findById(DEFAULT_ROOM_NAME)).thenReturn(Optional.of(room));

        // When the controller receives valid arguments
        controller.createSection(DEFAULT_SECTION_ID, DEFAULT_SUBJECT_ID, MTH,
                START, END, DEFAULT_ROOM_NAME, DEFAULT_FACULTY_NUMBER, redirectAttrs);

        // Then the saved section has the given id, subject, schedule, room and instructor
        ArgumentCaptor<Section> captor = ArgumentCaptor.forClass(Section.class);
        verify(sectionRepo).save(captor.capture());
        Section saved = captor.getValue();
        assertAll(
                () -> assertEquals(DEFAULT_SECTION_ID, saved.getSectionId()),
                () -> assertSame(DEFAULT_SUBJECT, saved.getSubject()),
                () -> assertEquals(MTH830to10, saved.getSchedule()),
                () -> assertSame(room, saved.getRoom()),
                () -> assertSame(instructor, saved.getInstructor())
        );
    }

    @Test
    void createSection_sets_success_flash_message_and_redirects() {
        // Given a subject, a room and a faculty that exist
        givenDefaultFaculty();
        when(subjectRepo.findById(DEFAULT_SUBJECT_ID)).thenReturn(Optional.of(DEFAULT_SUBJECT));
        when(roomRepo.findById(DEFAULT_ROOM_NAME)).thenReturn(Optional.of(newDefaultRoom()));

        // When the section is created
        String view = controller.createSection(DEFAULT_SECTION_ID, DEFAULT_SUBJECT_ID, MTH,
                START, END, DEFAULT_ROOM_NAME, DEFAULT_FACULTY_NUMBER, redirectAttrs);

        // Then a success message is flashed and the admin is redirected to the GET method
        verify(redirectAttrs).addFlashAttribute("sectionSuccessMessage",
                "Successfully created new section " + DEFAULT_SECTION_ID);
        assertEquals("redirect:sections", view);
    }

    @Test
    void createSection_with_unknown_subject_throws_and_saves_nothing() {
        // Given a subject id that is not in the repository
        // (the mock returns an empty Optional by default)

        // When a section is created with it
        NoSuchElementException exception = assertThrows(NoSuchElementException.class,
                () -> controller.createSection(DEFAULT_SECTION_ID, "missingSubject", MTH,
                        START, END, DEFAULT_ROOM_NAME, DEFAULT_FACULTY_NUMBER, redirectAttrs));

        // Then the message names the missing id and nothing is saved
        assertTrue(exception.getMessage().contains("missingSubject"));
        verify(sectionRepo, never()).save(any());
    }

    @Test
    void createSection_with_unknown_room_throws_and_saves_nothing() {
        // Given a subject that exists and a room name that does not
        when(subjectRepo.findById(DEFAULT_SUBJECT_ID)).thenReturn(Optional.of(DEFAULT_SUBJECT));

        // When a section is created with that room
        NoSuchElementException exception = assertThrows(NoSuchElementException.class,
                () -> controller.createSection(DEFAULT_SECTION_ID, DEFAULT_SUBJECT_ID, MTH,
                        START, END, "missingRoom", DEFAULT_FACULTY_NUMBER, redirectAttrs));

        // Then the message names the missing room and nothing is saved
        assertTrue(exception.getMessage().contains("missingRoom"));
        verify(sectionRepo, never()).save(any());
    }

    @Test
    void createSection_with_unknown_faculty_throws_and_saves_nothing() {
        // Given a subject and a room that exist, and a faculty number that does not
        when(subjectRepo.findById(DEFAULT_SUBJECT_ID)).thenReturn(Optional.of(DEFAULT_SUBJECT));
        when(roomRepo.findById(DEFAULT_ROOM_NAME)).thenReturn(Optional.of(newDefaultRoom()));

        // When a section is created with that faculty number
        NoSuchElementException exception = assertThrows(NoSuchElementException.class,
                () -> controller.createSection(DEFAULT_SECTION_ID, DEFAULT_SUBJECT_ID, MTH,
                        START, END, DEFAULT_ROOM_NAME, UNKNOWN_FACULTY_NUMBER, redirectAttrs));

        // Then the message names the missing faculty number and nothing is saved
        assertTrue(exception.getMessage().contains(String.valueOf(UNKNOWN_FACULTY_NUMBER)));
        verify(sectionRepo, never()).save(any());
    }

    @Test
    void createSection_with_room_schedule_conflict_propagates_and_saves_nothing() {
        // Given a room that already hosts another section at the same schedule
        Room room = newDefaultRoom();
        Faculty instructor = givenDefaultFaculty();
        new Section("OtherSection", DEFAULT_SUBJECT, MTH830to10, room,
                newFaculty(DEFAULT_FACULTY_NUMBER + 1, "Bob", "Brown"));
        when(subjectRepo.findById(DEFAULT_SUBJECT_ID)).thenReturn(Optional.of(DEFAULT_SUBJECT));
        when(roomRepo.findById(DEFAULT_ROOM_NAME)).thenReturn(Optional.of(room));

        // When a section is created at an overlapping schedule in that room
        // Then the conflict propagates, so handleException() can show it
        // (ScheduleConflictException is package-private, so check it by name)
        EnlistmentException exception = assertThrows(EnlistmentException.class,
                () -> controller.createSection(DEFAULT_SECTION_ID, DEFAULT_SUBJECT_ID, MTH,
                        START, END, DEFAULT_ROOM_NAME, instructor.getFacultyNumber(), redirectAttrs));
        assertEquals("ScheduleConflictException", exception.getClass().getSimpleName());

        // And nothing is saved
        verify(sectionRepo, never()).save(any());
    }

    @Test
    void createSection_with_non_alphanumeric_section_id_throws_illegal_argument_and_saves_nothing() {
        // Given a subject, a room and a faculty that exist
        givenDefaultFaculty();
        when(subjectRepo.findById(DEFAULT_SUBJECT_ID)).thenReturn(Optional.of(DEFAULT_SUBJECT));
        when(roomRepo.findById(DEFAULT_ROOM_NAME)).thenReturn(Optional.of(newDefaultRoom()));

        // When the section id is not alphanumeric
        // Then IllegalArgumentException is thrown; handleException() does not catch it, so the admin sees a 500 page
        assertThrows(IllegalArgumentException.class,
                () -> controller.createSection("bad id!", DEFAULT_SUBJECT_ID, MTH,
                        START, END, DEFAULT_ROOM_NAME, DEFAULT_FACULTY_NUMBER, redirectAttrs));
        verify(sectionRepo, never()).save(any());
    }

    @Test
    void createSection_with_period_not_on_30_minute_boundary_throws_and_saves_nothing() {
        // Given a subject, a room and a faculty that exist
        givenDefaultFaculty();
        when(subjectRepo.findById(DEFAULT_SUBJECT_ID)).thenReturn(Optional.of(DEFAULT_SUBJECT));
        when(roomRepo.findById(DEFAULT_ROOM_NAME)).thenReturn(Optional.of(newDefaultRoom()));

        // When the start time is not on :00 or :30
        // Then InvalidTimeException is thrown (package-private, so check it by name)
        EnlistmentException exception = assertThrows(EnlistmentException.class,
                () -> controller.createSection(DEFAULT_SECTION_ID, DEFAULT_SUBJECT_ID, MTH,
                        "08:45", END, DEFAULT_ROOM_NAME, DEFAULT_FACULTY_NUMBER, redirectAttrs));
        assertEquals("InvalidTimeException", exception.getClass().getSimpleName());
        verify(sectionRepo, never()).save(any());
    }

    @Test
    void createSection_with_existing_section_id_throws_and_saves_nothing() {
        // Given a section id that already exists in the repository
        when(sectionRepo.existsById(DEFAULT_SECTION_ID)).thenReturn(true);

        // When creating a section with that existing id
        // Then DuplicateSectionException is thrown and nothing is saved
        assertThrows(DuplicateSectionException.class,
                () -> controller.createSection(DEFAULT_SECTION_ID, DEFAULT_SUBJECT_ID, MTH,
                        START, END, DEFAULT_ROOM_NAME, DEFAULT_FACULTY_NUMBER, redirectAttrs));
        verify(sectionRepo, never()).save(any());
    }

    @Test
    void createSection_with_instructor_schedule_conflict_propagates_and_saves_nothing() {
        Faculty instructor = givenDefaultFaculty();
        Room otherRoom = newRoom("OtherRoom");
        new Section("OtherSection", DEFAULT_SUBJECT, MTH830to10, otherRoom, instructor);
        when(subjectRepo.findById(DEFAULT_SUBJECT_ID)).thenReturn(Optional.of(DEFAULT_SUBJECT));
        when(roomRepo.findById(DEFAULT_ROOM_NAME)).thenReturn(Optional.of(newDefaultRoom()));

        EnlistmentException e = assertThrows(EnlistmentException.class,
                () -> controller.createSection(DEFAULT_SECTION_ID, DEFAULT_SUBJECT_ID, MTH,
                        START, END, DEFAULT_ROOM_NAME, DEFAULT_FACULTY_NUMBER, redirectAttrs));
        assertEquals("ScheduleConflictException", e.getClass().getSimpleName());
        assertTrue(e.getMessage().contains(instructor.toString()));
        verify(sectionRepo, never()).save(any());
    }
}
