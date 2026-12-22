package com.warehouse.domain.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "users")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "telegram_id", nullable = false, unique = true)
    private Long telegramId;

    @Column(length = 100)
    private String username;

    @Column(name = "full_name", nullable = false)
    private String fullName;

    @Column(name = "manager_code", length = 32)
    private String managerCode;

    @Column(nullable = false, length = 32)
    private String role;

    @Column(name = "is_approved", nullable = false)
    private Boolean isApproved;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
}
