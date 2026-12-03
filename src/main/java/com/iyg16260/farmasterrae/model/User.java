package com.iyg16260.farmasterrae.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import org.hibernate.annotations.Where;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.server.ResponseStatusException;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

@Entity
@Data
@EqualsAndHashCode (onlyExplicitlyIncluded = true)
@Table (name = "users")
@Where (clause = "deletedAt IS NULL") // Deprecated, pero más sencillo
public class User implements UserDetails, Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue (strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    Long id;

    @Column (unique = true)
    String username;

    String fullName;

    @PrePersist
    @PreUpdate
    private void preSave() throws ResponseStatusException {
        if (this.deletedAt == null) {
            this.username = normalizeAndValidate(this.username);
        }
    }

    String password;

    @Column (unique = true)
    String email;

    String phone;

    String address;

    LocalDateTime deletedAt;

    @ManyToOne (fetch = FetchType.EAGER)
    @JoinColumn (name = "profileId", nullable = false)
    Profile profile;

    @OneToMany (mappedBy = "userModified", fetch = FetchType.LAZY, cascade = CascadeType.REMOVE)
    @JsonIgnore
    @ToString.Exclude
    List<Product> productList;

    @OneToMany (mappedBy = "user", fetch = FetchType.LAZY, cascade = CascadeType.REMOVE)
    @ToString.Exclude
    List<Order> orderList;

    @OneToMany (mappedBy = "user", fetch = FetchType.LAZY, cascade = CascadeType.REMOVE)
    @ToString.Exclude
    List<Review> reviewList;

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + profile.getType()));
    }

    @Override
    public boolean isAccountNonExpired() {
        return UserDetails.super.isAccountNonExpired();
    }

    @Override
    public boolean isAccountNonLocked() {
        return UserDetails.super.isAccountNonLocked();
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return UserDetails.super.isCredentialsNonExpired();
    }

    @Override
    public boolean isEnabled() {
        return this.deletedAt == null;
    }

    private String normalizeAndValidate(String input) throws ResponseStatusException {
        if (input == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El nombre de usuario no puede ser nulo");
        }
        input = input.trim();
        if (!input.matches("^[a-zA-Z0-9_]{3,20}$")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "El nombre de usuario debe tener entre 3 y 20 caracteres alfanuméricos sin espacios.");
        }
        return input.toLowerCase(Locale.ROOT);
    }
}
