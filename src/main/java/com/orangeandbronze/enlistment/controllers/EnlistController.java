package com.orangeandbronze.enlistment.controllers;

import com.orangeandbronze.enlistment.domain.*;
import com.orangeandbronze.enlistment.repositories.*;
import com.orangeandbronze.enlistment.queries.*;

import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.stereotype.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.ui.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.*;
import org.springframework.web.servlet.view.*;

import java.util.*;
import java.util.function.*;


@Controller
@RequestMapping("enlist")
@SessionAttributes("student")
class EnlistController {

    private static final int MIN_STUDENT_NUMBER = 1;
    private static final int MAX_STUDENT_NUMBER = 3;

    private final SectionRepository sectionRepo;
    private final StudentRepository studentRepo;
    private final SectionReadModel sectionReadModel;

    EnlistController(SectionRepository sectionRepo, StudentRepository studentRepo,
                     SectionReadModel sectionReadModel) {
        this.sectionRepo = sectionRepo;
        this.studentRepo = studentRepo;
        this.sectionReadModel = sectionReadModel;
    }

    @ModelAttribute
    public void initStudent(Model model, Integer studentNumber) {
        Student student = (Student) model.getAttribute("student");
        if (studentNumber == null && student == null) {
            throw new LoginException("both studentNumber & student are null");
        }
        if (studentNumber != null && (studentNumber < MIN_STUDENT_NUMBER || studentNumber > MAX_STUDENT_NUMBER)) {
            throw new LoginException("studentNumber out of range, was: " + studentNumber);
        }
        if (studentNumber != null) {
            student = studentRepo.findById(studentNumber).orElseThrow(() -> new NoSuchElementException("No student for studentNumber " + studentNumber));
            model.addAttribute(student);
        }
        model.addAttribute("isRetry", false);

    }

    @ExceptionHandler(LoginException.class)
    public RedirectView home() {
        return new RedirectView("login.html");
    }


    @GetMapping
    public String showSections(Model model, @ModelAttribute Student student) {
        int studentNumber = student.getStudentNumber();
        model.addAttribute("enlistedSections", sectionReadModel.findEnlistedSections(studentNumber));
        model.addAttribute("availableSections", sectionReadModel.findAvailableSections(studentNumber));
        return "enlist";
    }

    @PostMapping
    @Transactional
    public String enlistOrCancel(@RequestParam String sectionId,
                                 @RequestParam UserAction userAction, Model model) {
        int studentNumber = ((Student) model.getAttribute("student")).getStudentNumber();
        Student student = studentRepo.findById(studentNumber).orElseThrow(
                () -> new NoSuchElementException("No student for studentNumber " + studentNumber));
        sectionRepo.setSectionLockTimeout();
        Section section = sectionRepo.findByIdForUpdate(sectionId).orElseThrow(
                () -> new NoSuchElementException("No section for sectionId " + sectionId));
        userAction.act(student, section);
        studentRepo.save(student);
        sectionRepo.save(section);
        updateStudentAfterCommit(model, student);
        return "redirect:enlist";
    }

    private void updateStudentAfterCommit(Model model, Student student) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            model.addAttribute("student", student);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                model.addAttribute("student", student);
            }
        });
    }

    @ExceptionHandler(EnlistmentException.class)
    public String handleException(RedirectAttributes redirectAttrs, EnlistmentException e) {
        redirectAttrs.addFlashAttribute("enlistmentExceptionMessage", e.getMessage());
        return "redirect:enlist";
    }

    @ExceptionHandler(PessimisticLockingFailureException.class)
    public String handlePessimisticLockFailure(RedirectAttributes redirectAttrs) {
        redirectAttrs.addFlashAttribute("enlistmentExceptionMessage", "The section is busy. Please try again.");
        return "redirect:enlist";
    }

}

enum UserAction {
    ENLIST(Student::enlist),
    CANCEL(Student::cancel);

    private final BiConsumer<Student, Section> action;

    UserAction(BiConsumer<Student, Section> action) {
        this.action = action;
    }

    void act(Student student, Section section) {
        action.accept(student, section);
    }

}
