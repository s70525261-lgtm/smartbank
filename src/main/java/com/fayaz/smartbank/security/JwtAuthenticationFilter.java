package com.fayaz.smartbank.security;

import com.fayaz.smartbank.entity.*;
import com.fayaz.smartbank.repository.UserRepository;
import com.fayaz.smartbank.enterprise.EnterpriseAccess;
import com.fayaz.smartbank.enterprise.TenantContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.IOException;
import java.util.List;

@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {
    private final JwtService jwtService;
    private final UserRepository userRepository;
    private final EnterpriseAccess enterprise;

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        String header=req.getHeader("Authorization");
        if(header!=null && header.startsWith("Bearer ") && SecurityContextHolder.getContext().getAuthentication()==null) {
            try {
                String token=header.substring(7).trim();
                if(jwtService.isTokenValid(token)) {
                    User user=userRepository.findByUsername(jwtService.extractUsername(token)).orElse(null);
                    if(user!=null && user.getStatus()==UserStatus.ACTIVE && user.getRole().name().equals(jwtService.extractRole(token)) && (!enterprise.requiresMfa(user)||jwtService.hasMfa(token))) {
                        String path=req.getRequestURI();
                        if(user.getRole()!=Role.PLATFORM_ADMIN) TenantContext.set(enterprise.tenant(new UsernamePasswordAuthenticationToken(user,null,List.of())).tenant());
                        if (!path.startsWith("/api/enterprise/") && !path.startsWith("/api/auth/") && !enterprise.legacyAllowed(user) && !(user.getRole()==Role.RISK_ANALYST && (path.startsWith("/api/risk/")||path.startsWith("/api/fraud-reports/")))) {
                            TenantContext.clear();
                            res.sendError(403,"This account is restricted to the enterprise workspace.");
                            return;
                        }
                        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                                user,null,List.of(new SimpleGrantedAuthority("ROLE_"+user.getRole().name()))));
                    }
                }
            } catch (Exception ex) {
                // Fail closed. No usernames, tokens, stack traces or provider errors in logs.
                SecurityContextHolder.clearContext();
                TenantContext.clear();
            }
        }
        try { chain.doFilter(req,res); } finally { TenantContext.clear(); }
    }
}
