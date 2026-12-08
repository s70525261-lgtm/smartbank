package com.fayaz.smartbank.entity;

import jakarta.persistence.*;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(
    name = "devices",
    uniqueConstraints = {
        @UniqueConstraint(
            name = "uk_devices_customer_identifier",
            columnNames = {"customer_id", "device_identifier"}
        )
    }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Device {
    // Hibernate discriminator: immutable tenant on every persisted banking record.
    @org.hibernate.annotations.TenantId
    @jakarta.persistence.Column(name="tenant_code", nullable=false, length=32, updatable=false)
    @com.fasterxml.jackson.annotation.JsonIgnore
    private String tenantCode;


    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
        name = "customer_id",
        nullable = false
    )
    @JsonIgnore
    private Customer customer;

    @Column(
        name = "device_identifier",
        nullable = false,
        length = 255
    )
    private String deviceIdentifier;

    @Column(
        name = "device_name",
        nullable = false,
        length = 100
    )
    private String deviceName;

    @Column(
        name = "trusted",
        nullable = false
    )
    private boolean trusted;

    @JsonIgnore @Column(length=64) private String releaseCredentialHash;

    @Column(
        name = "last_ip_address",
        length = 45
    )
    private String lastIpAddress;

    @Column(name = "last_seen_at")
    private LocalDateTime lastSeenAt;

    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now();

        createdAt = now;
        updatedAt = now;

        if (lastSeenAt == null) {
            lastSeenAt = now;
        }
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }
}