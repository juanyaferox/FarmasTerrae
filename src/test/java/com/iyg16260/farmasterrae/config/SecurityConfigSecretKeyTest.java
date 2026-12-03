package com.iyg16260.farmasterrae.config;

import com.iyg16260.farmasterrae.support.TestCredentials;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SecurityConfigSecretKeyTest {

    private static final String H2_CONSOLE_PATH = "/h2-console";

    static Stream<String> weakKeys() {
        return Stream.of(TestCredentials.secretKeyOfLength(SecurityConfig.MIN_KEY_LENGTH - 1));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "   ")
    @MethodSource("weakKeys")
    void rejectsMissingOrShortKeys(String rememberMeKey) {
        assertThatThrownBy(() -> new SecurityConfig(rememberMeKey, false, H2_CONSOLE_PATH))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("app.security");
    }

    @Test
    void acceptsAKeyOfTheMinimumLength() {
        String rememberMeKey = TestCredentials.secretKeyOfLength(SecurityConfig.MIN_KEY_LENGTH);

        assertThatCode(() -> new SecurityConfig(rememberMeKey, false, H2_CONSOLE_PATH)).doesNotThrowAnyException();
    }
}
