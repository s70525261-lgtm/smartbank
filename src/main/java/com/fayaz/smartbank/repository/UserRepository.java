package com.fayaz.smartbank.repository;

import com.fayaz.smartbank.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;

import com.fayaz.smartbank.entity.Role;

import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByUsername(String username);

    Optional<User> findByEmail(String email);

    boolean existsByUsername(String username);

    boolean existsByEmail(String email);

    // Legacy notifications must never reach employees from another institution.
    @org.springframework.data.jpa.repository.Query(value="SELECT u.* FROM users u LEFT JOIN sb_membership m ON u.id=m.user_id WHERE u.role=:#{#role.name()} AND COALESCE(m.tenant,'SMARTBANK')=:tenant",nativeQuery=true)
    List<User> findByRoleInTenant(@org.springframework.data.repository.query.Param("role") Role role,@org.springframework.data.repository.query.Param("tenant") String tenant);
    default List<User> findByRole(Role role){return findByRoleInTenant(role,com.fayaz.smartbank.enterprise.TenantContext.current());}
}