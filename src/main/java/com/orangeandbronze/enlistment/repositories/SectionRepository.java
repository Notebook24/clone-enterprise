package com.orangeandbronze.enlistment.repositories;

import com.orangeandbronze.enlistment.domain.Section;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface SectionRepository extends JpaRepository<Section, String> {

  /** How long a request waits for a section row lock before failing. A String because annotation values must be constants. */
    String LOCK_TIMEOUT_MILLIS = "2000";

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = LOCK_TIMEOUT_MILLIS))
    @Query("select s from Section s where s.sectionId = :sectionId")
    Optional<Section> findByIdForUpdate(@Param("sectionId") String sectionId);
}
