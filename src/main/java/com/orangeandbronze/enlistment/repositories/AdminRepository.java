package com.orangeandbronze.enlistment.repositories;

import com.orangeandbronze.enlistment.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.*;

import java.util.Optional;

@Repository
public interface AdminRepository extends JpaRepository<Admin, Integer> {

    @Query("""
            SELECT new com.orangeandbronze.enlistment.repositories.AdminRow(a.id, a.firstname, a.lastname)
            FROM Admin a WHERE a.id = :id
            """)
    Optional<AdminRow> findAdminRowById(@Param("id") int id);
}
