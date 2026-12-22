package com.warehouse.repository;

import com.warehouse.domain.entity.Client;
import com.warehouse.domain.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ClientRepository extends JpaRepository<Client, Long> {
    List<Client> findAllByManagerOrderByLegalNameAsc(User manager);
}
