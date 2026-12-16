package com.cycads.app.wallora.account.query;

import com.cycads.app.wallora.account.domain.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByPhone(String phone);

    Optional<User> findByEmail(String email);

    long countByRoleAndStatus(String role, String status);

    long countByRole(String role);
}
