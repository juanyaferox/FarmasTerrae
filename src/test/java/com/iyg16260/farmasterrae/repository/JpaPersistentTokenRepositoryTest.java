package com.iyg16260.farmasterrae.repository;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.web.authentication.rememberme.PersistentRememberMeToken;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest(properties = "spring.sql.init.mode=never")
@Import(JpaPersistentTokenRepository.class)
class JpaPersistentTokenRepositoryTest {

    private static final Date LAST_USED = Date.from(Instant.parse("2026-01-15T10:30:00Z"));

    private final JpaPersistentTokenRepository repository;
    private final PersistentLoginRepository persistentLoginRepository;

    @Autowired
    JpaPersistentTokenRepositoryTest(JpaPersistentTokenRepository repository,
                                     PersistentLoginRepository persistentLoginRepository) {
        this.repository = repository;
        this.persistentLoginRepository = persistentLoginRepository;
    }

    @Test
    void storesSeriesAndReadsThemBackWithTheSameUtcInstant() {
        repository.createNewToken(new PersistentRememberMeToken("alice", "series-a", "value-a", LAST_USED));

        PersistentRememberMeToken stored = repository.getTokenForSeries("series-a");

        assertThat(stored.getUsername()).isEqualTo("alice");
        assertThat(stored.getSeries()).isEqualTo("series-a");
        assertThat(stored.getTokenValue()).isEqualTo("value-a");
        assertThat(stored.getDate()).isEqualTo(LAST_USED);
        assertThat(persistentLoginRepository.findById("series-a"))
                .hasValueSatisfying(login -> assertThat(login.getLastUsed()).hasHour(10).hasMinute(30));
    }

    @Test
    void rotatesTheValueAndTimestampOfAnExistingSeries() {
        repository.createNewToken(new PersistentRememberMeToken("bob", "series-b", "value-b", LAST_USED));
        Date later = Date.from(LAST_USED.toInstant().plus(1, ChronoUnit.HOURS));

        repository.updateToken("series-b", "rotated-b", later);

        PersistentRememberMeToken stored = repository.getTokenForSeries("series-b");
        assertThat(stored.getTokenValue()).isEqualTo("rotated-b");
        assertThat(stored.getDate()).isEqualTo(later);
    }

    @Test
    void updatingAnUnknownSeriesIsANoOp() {
        repository.updateToken("missing-series", "ignored", LAST_USED);

        assertThat(persistentLoginRepository.count()).isZero();
    }

    @Test
    void unknownSeriesReturnsNull() {
        assertThat(repository.getTokenForSeries("missing-series")).isNull();
    }

    @Test
    void removesOnlyTheTokensOfTheGivenUser() {
        repository.createNewToken(new PersistentRememberMeToken("carol", "series-c1", "value-c1", LAST_USED));
        repository.createNewToken(new PersistentRememberMeToken("carol", "series-c2", "value-c2", LAST_USED));
        repository.createNewToken(new PersistentRememberMeToken("dave", "series-d", "value-d", LAST_USED));

        repository.removeUserTokens("carol");

        assertThat(persistentLoginRepository.findAll())
                .extracting("series")
                .containsExactly("series-d");
    }
}
