package com.iyg16260.farmasterrae.utils;

import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;

class ResetTokenUtilsTest {

    /** SHA-256 test vector from FIPS 180-2 for the input "abc". */
    private static final String ABC_DIGEST = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";

    @Test
    void generatesDistinctUrlSafeValuesOf32Bytes() {
        String first = ResetTokenUtils.generateRawToken();
        String second = ResetTokenUtils.generateRawToken();

        assertThat(first).isNotEqualTo(second).matches("[A-Za-z0-9_-]{43}");
        assertThat(Base64.getUrlDecoder().decode(first)).hasSize(32);
    }

    @Test
    void hashesWithLowercaseHexSha256() {
        assertThat(ResetTokenUtils.hashToken("abc")).isEqualTo(ABC_DIGEST);
    }
}
