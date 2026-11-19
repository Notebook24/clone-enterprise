package com.orangeandbronze.enlistment.repositories;

import com.orangeandbronze.enlistment.domain.Room;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface RoomRepository extends JpaRepository<Room, String> {
}
