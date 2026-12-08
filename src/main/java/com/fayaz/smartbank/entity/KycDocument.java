package com.fayaz.smartbank.entity;
import jakarta.persistence.*;
import lombok.*;
import com.fasterxml.jackson.annotation.JsonIgnore;

@Entity @Table(name="kyc_documents",uniqueConstraints=@UniqueConstraint(columnNames={"submission_id","kind"}))
@Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor
public class KycDocument {
    // Hibernate discriminator: immutable tenant on every persisted banking record.
    @org.hibernate.annotations.TenantId
    @jakarta.persistence.Column(name="tenant_code", nullable=false, length=32, updatable=false)
    @com.fasterxml.jackson.annotation.JsonIgnore
    private String tenantCode;

    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
    @Column(name="submission_id",nullable=false) private Long submissionId;
    @Column(nullable=false,length=10) private String kind;
    @Column(nullable=false,length=50) private String fileName;
    @JsonIgnore @Lob @Column(nullable=false,columnDefinition="LONGBLOB") private byte[] content;
}
