package cn.com.vastbase.vastcortex.auth;

import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import static org.junit.jupiter.api.Assertions.assertTrue;

class AuthHashingTest {

    @Test
    void defaultAdminPasswordHashMatchesAdmin123() {
        assertTrue(new BCryptPasswordEncoder().matches(
                AuthConstants.SEEDED_DEFAULT_ADMIN_PASSWORD,
                AuthConstants.SEEDED_DEFAULT_ADMIN_PASSWORD_HASH));
    }
}
