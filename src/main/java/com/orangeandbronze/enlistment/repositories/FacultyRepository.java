package com.orangeandbronze.enlistment.repositories;

import com.orangeandbronze.enlistment.domain.*;
import org.springframework.data.jpa.repository.*;
import jakarta.persistence.LockModeType;
import org.springframework.stereotype.*;

import java.util.List;
import java.util.Optional;

@Repository
public interface FacultyRepository extends JpaRepository<Faculty, Integer> {

    @Lock(LockModeType.OPTIMISTIC_FORCE_INCREMENT)
    @Query("SELECT f FROM Faculty f WHERE f.facultyNumber = :facultyNumber")

    Optional<Faculty> findByIdForceIncrement(Integer facultyNumber);

    @Query("""
            SELECT new com.orangeandbronze.enlistment.repositories.FacultyRow(f.facultyNumber, f.firstname, f.lastname)
            FROM Faculty f ORDER BY f.facultyNumber
            """)
    List<FacultyRow> findInstructorRows();
}
