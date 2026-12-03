package com.iyg16260.farmasterrae.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Duration;
import java.time.Instant;

/** Single-use, time-limited password reset grant. Only the SHA-256 hash of the emailed value is kept. */
@Entity
@Table(name = "passwordResetTokens")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PasswordResetToken {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 64)
    private String tokenHash;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "userId", nullable = false)
    private User user;

    @Column(nullable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant expiresAt;

    private Instant usedAt;

    public static PasswordResetToken issue(User owner, String tokenHash, Instant issuedAt, Duration lifetime) {
        PasswordResetToken resetToken = new PasswordResetToken();
        resetToken.user = owner;
        resetToken.tokenHash = tokenHash;
        resetToken.createdAt = issuedAt;
        resetToken.expiresAt = issuedAt.plus(lifetime);
        return resetToken;
    }

    /** @return {@code true} if the grant has not been used and has not expired at {@code moment} */
    public boolean isUsableAt(Instant moment) {
        return usedAt == null && expiresAt.isAfter(moment);
    }

    public void markUsedAt(Instant moment) {
        this.usedAt = moment;
    }
}
