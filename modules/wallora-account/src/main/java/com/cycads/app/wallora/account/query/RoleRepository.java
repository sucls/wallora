package com.cycads.app.wallora.account.query;

import com.cycads.app.wallora.account.domain.Role;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface RoleRepository extends JpaRepository<Role, String> {

    List<Role> findAllByOrderBySortAscCodeAsc();
}
