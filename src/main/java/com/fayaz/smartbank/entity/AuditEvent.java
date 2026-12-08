package com.fayaz.smartbank.entity;
import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

@Entity @Table(name="audit_events")
@Getter @Builder @NoArgsConstructor @AllArgsConstructor
public class AuditEvent {
    // Hibernate discriminator: immutable tenant on every persisted banking record.
    @org.hibernate.annotations.TenantId
    @jakarta.persistence.Column(name="tenant_code", nullable=false, length=32, updatable=false)
    @com.fasterxml.jackson.annotation.JsonIgnore
    private String tenantCode;

    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
    @Column(nullable=false) private Long actorId;
    @Column(nullable=false,length=30) private String actorRole;
    @Column(nullable=false,length=40) private String action;
    @Column(nullable=false) private Long customerId;
    @Column(nullable=false) private Long submissionId;
    @Column(nullable=false) private LocalDateTime occurredAt;
    @Column(length=64) private String ipAddress;
    @Column(length=500) private String details;
}
