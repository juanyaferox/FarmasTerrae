package com.iyg16260.farmasterrae.model;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class UserTest {

    @Test
    void activeUsersAreEnabled() {
        assertThat(new User().isEnabled()).isTrue();
    }

    @Test
    void softDeletedUsersAreDisabled() {
        User user = new User();
        user.setDeletedAt(LocalDateTime.now());

        assertThat(user.isEnabled()).isFalse();
    }
}
