package com.orangeandbronze.enlistment.repositories;

import com.orangeandbronze.enlistment.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.stereotype.*;

import java.util.List;

@Repository
public interface SubjectRepository extends JpaRepository<Subject, String> {

    @Query("SELECT s.subjectId FROM Subject s ORDER BY s.subjectId")
    List<String> findSubjectIds();
}
