package com.fayaz.smartbank.entity;

import jakarta.persistence.*;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(
    name = "transactions",
    uniqueConstraints = {
        @UniqueConstraint(
            name = "uk_transactions_reference",
            columnNames = "transaction_reference"
        )
    }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Transaction {
    // Hibernate discriminator: immutable tenant on every persisted banking record.
    @org.hibernate.annotations.TenantId
    @jakarta.persistence.Column(name="tenant_code", nullable=false, length=32, updatable=false)
    @com.fasterxml.jackson.annotation.JsonIgnore
    private String tenantCode;

    @Column(name="policy_version") private Integer policyVersion;


    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(
        name = "transaction_reference",
        nullable = false,
        unique = true,
        length = 30
    )
    private String transactionReference;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
        name = "source_account_id",
        nullable = false
    )
    @JsonIgnore
    private Account sourceAccount;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(
        name = "beneficiary_id"
    )
    @JsonIgnore
    private Beneficiary beneficiary;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "destination_account_id")
    @JsonIgnore
    private Account destinationAccount;

    @Enumerated(EnumType.STRING)
    @Column(
        name = "transaction_type",
        nullable = false,
        length = 20
    )
    private TransactionType transactionType;

    @Column(
        nullable = false,
        precision = 19,
        scale = 2
    )
    private BigDecimal amount;

    @Column(
        length = 255
    )
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(
        nullable = false,
        length = 20
    )
    private TransactionStatus status;

    @Column(
        name = "risk_score",
        nullable = false
    )
    private Integer riskScore;

    @Column(
        name = "risk_reason",
        length = 500
    )
    private String riskReason;

    @Column(length = 500)
    private String riskCodes;

    // Legacy field retained for additive production schema updates.
    private LocalDateTime releaseAfter;
    private LocalDateTime holdUntil;
    @Enumerated(EnumType.STRING) private HoldMode holdMode;
    @Enumerated(EnumType.STRING) private ReleasedVia releasedVia;
    @JsonIgnore @Column(length=64, unique=true) private String cancelTokenHash;
    @JsonIgnore private String cancelNonce;
    @Column(length=255) private String failureReason;

    @JsonIgnore
    private String otpHash;
    @JsonIgnore
    private LocalDateTime otpExpiresAt;
    @JsonIgnore
    private LocalDateTime otpSentAt;
    @JsonIgnore
    private Integer otpAttempts;
    @JsonIgnore
    private Integer otpSendCount;

    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now();

        createdAt = now;
        updatedAt = now;

        if (riskScore == null) {
            riskScore = 0;
        }

        if (status == null) {
            status = TransactionStatus.PENDING;
        }
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }
}