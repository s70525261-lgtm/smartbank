package com.fayaz.smartbank.enterprise;

import com.fayaz.smartbank.entity.*;
import com.fayaz.smartbank.repository.UserRepository;
import com.fayaz.smartbank.security.JwtService;
import com.fayaz.smartbank.service.AuthService;
import com.fayaz.smartbank.service.MailService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDateTime;
import java.security.SecureRandom;
import java.util.Map;

@Service
public class EnterpriseMfa {
    private final JdbcTemplate db;
    private final UserRepository users;
    private final EnterpriseAccess access;
    private final PasswordEncoder passwords;
    private final MailService mail;
    private final JwtService jwt;
    private final SecureRandom random=new SecureRandom();
    public EnterpriseMfa(JdbcTemplate db,UserRepository users,EnterpriseAccess access,PasswordEncoder passwords,MailService mail,JwtService jwt){
        this.db=db;this.users=users;this.access=access;this.passwords=passwords;this.mail=mail;this.jwt=jwt;
    }
    @Transactional public Object afterPassword(AuthService.AuthResponse response){
        User u=users.findByUsername(response.username()).orElseThrow();
        if(!access.requiresMfa(u))return response;
        // Serialize challenges for the user and enforce a resend cooldown.
        db.queryForList("SELECT id FROM users WHERE id=? FOR UPDATE",u.getId());
        if(Boolean.TRUE.equals(db.queryForObject("SELECT COUNT(*)>0 FROM sb_login_challenge WHERE user_id=? AND expires_at>DATE_ADD(CURRENT_TIMESTAMP,INTERVAL 4 MINUTE) AND consumed=FALSE",Boolean.class,u.getId())))
            throw new IllegalStateException("A code was recently sent. Wait one minute before signing in again.");
        String challenge=EnterpriseService.id(),code=String.format("%06d",random.nextInt(1_000_000));
        db.update("DELETE FROM sb_login_challenge WHERE user_id=?",u.getId());
        db.update("INSERT INTO sb_login_challenge(id,user_id,otp_hash,expires_at) VALUES(?,?,?,?)",challenge,u.getId(),passwords.encode(code),LocalDateTime.now().plusMinutes(5));
        mail.send(u.getEmail(),"SmartBank privileged sign-in code","Your SmartBank sign-in code is "+code+". It expires in five minutes. Never share it.");
        return Map.of("mfaRequired",true,"challengeId",challenge,"message","Enter the 6-digit code sent to the registered email.");
    }
    public record Verify(String challengeId,String otp){}
    static class InvalidCode extends IllegalArgumentException { InvalidCode(){super("Invalid or expired verification code.");} }
    @Transactional(noRollbackFor=InvalidCode.class) public AuthService.AuthResponse verify(Verify r){
        if(r.challengeId()==null||r.challengeId().length()!=36||r.otp()==null||!r.otp().matches("[0-9]{6}"))throw new InvalidCode();
        var rows=db.queryForList("SELECT user_id,otp_hash,attempts,consumed,expires_at>CURRENT_TIMESTAMP AS valid FROM sb_login_challenge WHERE id=? FOR UPDATE",r.challengeId());
        if(rows.isEmpty())throw new InvalidCode();
        var row=rows.getFirst();
        if(EnterprisePolicy.bool(row.get("consumed"))||!EnterprisePolicy.bool(row.get("valid"))||((Number)row.get("attempts")).intValue()>=5)throw new InvalidCode();
        if(!passwords.matches(r.otp(),(String)row.get("otp_hash"))){
            db.update("UPDATE sb_login_challenge SET attempts=attempts+1 WHERE id=?",r.challengeId());throw new InvalidCode();
        }
        User user=users.findById(((Number)row.get("user_id")).longValue()).orElseThrow(InvalidCode::new);
        if(user.getStatus()!=UserStatus.ACTIVE||!access.requiresMfa(user))throw new InvalidCode();
        db.update("UPDATE sb_login_challenge SET consumed=TRUE WHERE id=?",r.challengeId());
        return new AuthService.AuthResponse(jwt.generateMfaToken(user.getUsername(),user.getRole().name()),user.getUsername(),user.getEmail(),user.getRole().name());
    }
}
