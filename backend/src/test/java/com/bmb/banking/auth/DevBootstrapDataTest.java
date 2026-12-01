package com.bmb.banking.auth;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DevBootstrapDataTest {
    @Test
    void refusesToSeedWhenNoBootstrapPasswordIsConfigured() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
        when(jdbc.queryForObject("SELECT COUNT(*) FROM branches", Integer.class)).thenReturn(1);
        when(jdbc.queryForObject("SELECT COUNT(*) FROM app_users", Integer.class)).thenReturn(0);

        DevBootstrapData bootstrap = new DevBootstrapData(jdbc, passwordEncoder, "", false);

        assertThrows(IllegalStateException.class, () -> bootstrap.run(null));
    }
}
