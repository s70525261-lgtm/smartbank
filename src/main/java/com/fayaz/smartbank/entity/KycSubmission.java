package com.fayaz.smartbank.entity;
import jakarta.persistence.*;
import lombok.*;
import java.time.*;

@Entity @Table(name="kyc_submissions", indexes=@Index(name="idx_kyc_queue",columnList="status,submitted_at"))
@Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor
public class KycSubmission {
    // Hibernate discriminator: immutable tenant on every persisted banking record.
    @org.hibernate.annotations.TenantId
    @jakarta.persistence.Column(name="tenant_code", nullable=false, length=32, updatable=false)
    @com.fasterxml.jackson.annotation.JsonIgnore
    private String tenantCode;

    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
    @Column(nullable=false) private Long customerId;
    @Column(nullable=false,length=100) private String fullName;
    @Column(nullable=false,length=15) private String phone;
    @Column(nullable=false) private LocalDate dateOfBirth;
    @Column(nullable=false,length=200) private String addressLine;
    @Column(nullable=false,length=60) private String city;
    @Column(nullable=false,length=60) private String state;
    @Column(nullable=false,length=6) private String pincode;
    @Column(nullable=false,length=25) private String documentType;
    @Enumerated(EnumType.STRING) @Column(nullable=false,length=20) private KycSubmissionStatus status;
    @Column(name="submitted_at",nullable=false) private LocalDateTime submittedAt;
    private LocalDateTime reviewedAt;
    private Long reviewerId;
    @Column(length=500) private String rejectionReason;
}
