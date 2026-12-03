package com.iyg16260.farmasterrae.repository;

import com.iyg16260.farmasterrae.model.PersistentLogin;
import org.springframework.security.web.authentication.rememberme.PersistentRememberMeToken;
import org.springframework.security.web.authentication.rememberme.PersistentTokenRepository;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Date;

/** Stores remember-me series in the {@code persistentLogins} table through JPA (UTC timestamps). */
@Repository
public class JpaPersistentTokenRepository implements PersistentTokenRepository {

    private final PersistentLoginRepository persistentLoginRepository;

    public JpaPersistentTokenRepository(PersistentLoginRepository persistentLoginRepository) {
        this.persistentLoginRepository = persistentLoginRepository;
    }

    @Override
    @Transactional
    public void createNewToken(PersistentRememberMeToken token) {
        persistentLoginRepository.save(toEntity(token));
    }

    @Override
    @Transactional
    public void updateToken(String series, String tokenValue, Date lastUsed) {
        persistentLoginRepository.findById(series).ifPresent(login -> {
            login.setTokenValue(tokenValue);
            login.setLastUsed(toUtcLocalDateTime(lastUsed));
            persistentLoginRepository.save(login);
        });
    }

    @Override
    @Transactional(readOnly = true)
    public PersistentRememberMeToken getTokenForSeries(String seriesId) {
        return persistentLoginRepository.findById(seriesId)
                .map(JpaPersistentTokenRepository::toRememberMeToken)
                .orElse(null);
    }

    @Override
    @Transactional
    public void removeUserTokens(String username) {
        persistentLoginRepository.deleteByUsername(username);
    }

    private static PersistentLogin toEntity(PersistentRememberMeToken token) {
        PersistentLogin login = new PersistentLogin();
        login.setSeries(token.getSeries());
        login.setUsername(token.getUsername());
        login.setTokenValue(token.getTokenValue());
        login.setLastUsed(toUtcLocalDateTime(token.getDate()));
        return login;
    }

    private static PersistentRememberMeToken toRememberMeToken(PersistentLogin login) {
        return new PersistentRememberMeToken(login.getUsername(), login.getSeries(),
                login.getTokenValue(), toUtcDate(login.getLastUsed()));
    }

    private static LocalDateTime toUtcLocalDateTime(Date date) {
        return LocalDateTime.ofInstant(date.toInstant(), ZoneOffset.UTC);
    }

    private static Date toUtcDate(LocalDateTime dateTime) {
        return Date.from(dateTime.toInstant(ZoneOffset.UTC));
    }
}
