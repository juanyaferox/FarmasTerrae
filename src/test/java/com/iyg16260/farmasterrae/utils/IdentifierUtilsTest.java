package com.iyg16260.farmasterrae.utils;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class IdentifierUtilsTest {

    @Test
    void identifiersAreTrimmedAndLowercased() {
        assertThat(IdentifierUtils.normalizeIdentifier("  Mixed.Case@Example.COM ")).isEqualTo("mixed.case@example.com");
    }

    @Test
    void nullBecomesAnEmptyIdentifier() {
        assertThat(IdentifierUtils.normalizeIdentifier(null)).isEmpty();
    }
}
