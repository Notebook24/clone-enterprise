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

    /** Maximum wait for a section row lock, in milliseconds. */
    String LOCK_TIMEOUT_MILLIS = "2000";

    // Hibernate's PostgreSQL dialect does not enforce positive JPA lock timeouts.
    @Query(value = "select set_config('lock_timeout', '" + LOCK_TIMEOUT_MILLIS + "ms', true)", nativeQuery = true)
    String setSectionLockTimeout();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = LOCK_TIMEOUT_MILLIS))
    @Query("select s from Section s where s.sectionId = :sectionId")
    Optional<Section> findByIdForUpdate(@Param("sectionId") String sectionId);
}
