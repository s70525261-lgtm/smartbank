package com.fayaz.smartbank.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "transfer_audit")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class TransferAudit {
    // Hibernate discriminator: immutable tenant on every persisted banking record.
    @org.hibernate.annotations.TenantId
    @jakarta.persistence.Column(name="tenant_code", nullable=false, length=32, updatable=false)
    @com.fasterxml.jackson.annotation.JsonIgnore
    private String tenantCode;

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, updatable = false)
    private String reference;
    @Column(updatable = false)
    private Long actorId;
    @Column(updatable=false) private String actorName;
    @Column(nullable = false, updatable = false)
    private String actorRole;
    @Column(nullable = false, updatable = false)
    private String action;
    @Column(length = 500, updatable = false)
    private String details;
    @Column(length = 64, updatable = false)
    private String ip;
    @Column(nullable = false, updatable = false)
    private LocalDateTime occurredAt;
}
