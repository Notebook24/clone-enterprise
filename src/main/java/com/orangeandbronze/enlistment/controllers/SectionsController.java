package com.orangeandbronze.enlistment.controllers;

import com.orangeandbronze.enlistment.domain.*;
import com.orangeandbronze.enlistment.repositories.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.retry.annotation.Backoff;
import org.springframework.retry.annotation.Retryable;
import org.springframework.stereotype.*;
import org.springframework.transaction.annotation.*;
import org.springframework.ui.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.*;

import java.time.LocalTime;
import java.util.*;

@Transactional
@Controller
@RequestMapping("sections")
@SessionAttributes("admin")
class SectionsController {

    private static final int MAX_CREATE_SECTION_ATTEMPTS = 5;
    private static final long MIN_BACKOFF_DELAY = 25;
    private static final long MAX_BACKOFF_DELAY = 100;
    private static final double BACKOFF_MULTIPLIER = 2.0;

    private final SubjectRepository subjectRepo;
    private final AdminRepository adminRepo;
    private final RoomRepository roomRepo;
    private final SectionRepository sectionRepo;
    private final FacultyRepository facultyRepo;

    public SectionsController(SubjectRepository subjectRepo, AdminRepository adminRepo, RoomRepository roomRepo,
                              SectionRepository sectionRepo, FacultyRepository facultyRepo) {
        // no null check for easier testing
        this.subjectRepo = subjectRepo;
        this.adminRepo = adminRepo;
        this.roomRepo = roomRepo;
        this.sectionRepo = sectionRepo;
        this.facultyRepo = facultyRepo;
    }

    @ModelAttribute("admin")
    public Admin admin(Integer id) {
        return adminRepo.findById(id).orElseThrow(() -> new NoSuchElementException("no admin found for adminId " + id));
    }

    @GetMapping
    public String showPage(Model model, Integer id) {
        Admin admin = id == null ? (Admin) model.getAttribute("admin") :
                adminRepo.findById(id).orElseThrow(() -> new NoSuchElementException("no admin found for adminId " + id));
        model.addAttribute("admin", admin);
        model.addAttribute("subjects", subjectRepo.findAll());
        model.addAttribute("rooms", roomRepo.findAll());
        model.addAttribute("instructors", facultyRepo.findAll());
        model.addAttribute("sections", sectionRepo.findAll());
        return "sections";
    }

    @PostMapping
    @Retryable(retryFor = OptimisticLockingFailureException.class,
               maxAttempts = MAX_CREATE_SECTION_ATTEMPTS,
               backoff = @Backoff(
                       delay = MIN_BACKOFF_DELAY,
                       maxDelay = MAX_BACKOFF_DELAY,
                       multiplier = BACKOFF_MULTIPLIER,
                       random = true
               )
    )
    public String createSection(@RequestParam String sectionId, @RequestParam String subjectId, @RequestParam Days days,
                                @RequestParam String start, @RequestParam String end, @RequestParam String roomName,
                                @RequestParam int facultyNumber, RedirectAttributes redirectAttrs) {

        checkSectionDoesNotExist(sectionId);
        Subject subject = findSubject(subjectId);
        Room room = findRoom(roomName);
        Faculty instructor = findInstructor(facultyNumber);
        sectionRepo.save(new Section(sectionId, subject, toSchedule(days, start, end), room, instructor));
        redirectAttrs.addFlashAttribute("sectionSuccessMessage", "Successfully created new section " + sectionId);
        return "redirect:sections";
    }

    private Schedule toSchedule(Days days, String start, String end) {
        return new Schedule(days, new Period(LocalTime.parse(start), LocalTime.parse(end)));
    }

    private void checkSectionDoesNotExist(String sectionId) {
        if (sectionRepo.existsById(sectionId)) {
            throw new DuplicateSectionException("Section with id " + sectionId + " already exists");
        }
    }

    private Subject findSubject(String subjectId) {
        return subjectRepo.findById(subjectId).orElseThrow(
                () -> new NoSuchElementException("no subject found for subjectId " + subjectId));
    }

    private Room findRoom(String roomName) {
        return roomRepo.findById(roomName).orElseThrow(
                () -> new NoSuchElementException("no room found for roomName " + roomName));
    }

    private Faculty findInstructor(int facultyNumber) {
        return facultyRepo.findByIdForceIncrement(facultyNumber).orElseThrow(
                () -> new NoSuchElementException("no faculty found for facultyNumber " + facultyNumber));
    }

    @ExceptionHandler(EnlistmentException.class)
    public String handleException(RedirectAttributes redirectAttrs, EnlistmentException e) {
        redirectAttrs.addFlashAttribute("sectionExceptionMessage", e.getMessage());
        return "redirect:sections";
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public String handleDataIntegrityViolation(RedirectAttributes redirectAttrs) {
        redirectAttrs.addFlashAttribute("sectionExceptionMessage", "Section already exists or violates constraint");
        return "redirect:sections";
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    public String handleOptimisticLockFailure(RedirectAttributes redirectAttrs) {
        redirectAttrs.addFlashAttribute("sectionExceptionMessage", "The room or instructor schedule changed during your request. Please try again.");
        return "redirect:sections";
    }
}
