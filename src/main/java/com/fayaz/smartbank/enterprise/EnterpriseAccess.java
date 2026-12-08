package com.fayaz.smartbank.enterprise;

import com.fayaz.smartbank.entity.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import java.util.*;

@Component
public class EnterpriseAccess {
    public static final String DEFAULT = "SMARTBANK";
    private final JdbcTemplate db;
    public EnterpriseAccess(JdbcTemplate db) { this.db = db; }

    public record Scope(String tenant, long actor, Role role) {
        public void require(Role... roles) {
            if (!Arrays.asList(roles).contains(role)) throw new AccessDeniedException("Permission denied.");
        }
    }
    public User user(Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof User u)
                || u.getStatus() != UserStatus.ACTIVE) throw new AccessDeniedException("Sign in required.");
        return u;
    }
    public Scope tenant(Authentication authentication) {
        User u = user(authentication);
        if (u.getRole() == Role.PLATFORM_ADMIN) throw new AccessDeniedException("Platform accounts cannot see institution records.");
        String code = membership(u.getId());
        if (u.getRole()==Role.BANK_ADMIN && db.queryForList("SELECT tenant FROM sb_membership WHERE user_id=?",String.class,u.getId()).isEmpty()) throw new AccessDeniedException("No institution membership.");
        if (Boolean.FALSE.equals(db.queryForObject("SELECT active FROM sb_organization WHERE code=?", Boolean.class, code)))
            throw new AccessDeniedException("Institution is suspended.");
        return new Scope(code,u.getId(),u.getRole());
    }
    public String membership(long id) {
        List<String> codes = db.queryForList("SELECT tenant FROM sb_membership WHERE user_id=?", String.class, id);
        return codes.isEmpty() ? DEFAULT : codes.getFirst();
    }
    public boolean requiresMfa(User user){return user.getRole()==Role.PLATFORM_ADMIN||user.getRole()==Role.BANK_ADMIN||(user.getRole()!=Role.CUSTOMER&&!DEFAULT.equals(membership(user.getId())));}
    // Banking APIs now use the Hibernate tenant discriminator; platform/admin accounts stay out.
    public boolean legacyAllowed(User user) {
        if (user.getRole() == Role.PLATFORM_ADMIN || user.getRole() == Role.BANK_ADMIN) return false;
        return user.getRole()==Role.BANK_OFFICER||user.getRole()==Role.CUSTOMER;
    }
}
