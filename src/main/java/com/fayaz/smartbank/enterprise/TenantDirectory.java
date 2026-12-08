package com.fayaz.smartbank.enterprise;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import java.util.List;
import java.util.Map;
import java.util.Locale;

@Component
public class TenantDirectory {
    private final JdbcTemplate db;
    public TenantDirectory(JdbcTemplate db){this.db=db;}
    public String active(String code){
        String c=code==null||code.isBlank()?EnterpriseAccess.DEFAULT:code.trim().toUpperCase(Locale.ROOT);
        if(!c.matches("[A-Z][A-Z0-9_-]{2,31}")||db.queryForList("SELECT code FROM sb_organization WHERE code=? AND active=TRUE",String.class,c).isEmpty())
            throw new IllegalArgumentException("Institution is unavailable.");
        return c;
    }
    public List<Map<String,Object>> publicInstitutions(){return db.queryForList("SELECT code,name,color FROM sb_organization WHERE active=TRUE ORDER BY demo, name");}
    public List<String> activeTenants(){return db.queryForList("SELECT code FROM sb_organization WHERE active=TRUE",String.class);}
    public void registration(String email,String tenant){db.update("INSERT INTO sb_registration_tenant(email,tenant) VALUES(?,?) ON DUPLICATE KEY UPDATE tenant=VALUES(tenant)",email,tenant);}
    public String registrationTenant(String email){
        var rows=db.queryForList("SELECT tenant FROM sb_registration_tenant WHERE email=?",String.class,email.trim().toLowerCase(Locale.ROOT));
        return active(rows.isEmpty()?EnterpriseAccess.DEFAULT:rows.getFirst());
    }
    public void enroll(long userId,String tenant){db.update("INSERT INTO sb_membership(user_id,tenant) VALUES(?,?)",userId,tenant);}
    public void finishRegistration(String email){db.update("DELETE FROM sb_registration_tenant WHERE email=?",email);}
    public String cancellationTenant(String hash){
        var rows=db.queryForList("SELECT tenant_code FROM transactions WHERE cancel_token_hash=?",String.class,hash);
        return rows.isEmpty()?null:rows.getFirst();
    }
}
