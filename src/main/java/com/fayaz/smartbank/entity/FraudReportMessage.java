package com.fayaz.smartbank.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/** One reply on a fraud report thread (currently written by bank officers). */
@Entity
@Table(name = "fraud_report_messages", indexes = @Index(name = "idx_frm_report", columnList = "report_id"))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FraudReportMessage {
    // Hibernate discriminator: immutable tenant on every persisted banking record.
    @org.hibernate.annotations.TenantId
    @jakarta.persistence.Column(name="tenant_code", nullable=false, length=32, updatable=false)
    @com.fasterxml.jackson.annotation.JsonIgnore
    private String tenantCode;


    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "report_id", nullable = false)
    private Long reportId;

    @Column(name = "author_role", nullable = false, length = 20)
    private String authorRole;

    @Column(name = "author_name", nullable = false, length = 100)
    private String authorName;

    @Column(nullable = false, length = 2000)
    private String message;

    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
    }
}
