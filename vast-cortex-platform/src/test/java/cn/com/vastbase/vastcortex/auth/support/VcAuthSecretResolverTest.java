package cn.com.vastbase.vastcortex.auth.support;

import cn.com.vastbase.vastcortex.auth.AuthConstants;
import cn.com.vastbase.vastcortex.auth.entity.AuthSecret;
import cn.com.vastbase.vastcortex.auth.mapper.AuthSecretMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;

import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class VcAuthSecretResolverTest {

    private static final String ROW = "test-row";
    private static final String LABEL = "test.config";
    private static final String ENV = "TEST_ENV";

    @Mock
    private AuthSecretMapper mapper;

    @Test
    void prefersConfiguredSecret() {
        VcAuthSecretResolver resolver = new VcAuthSecretResolver(mapper);
        assertEquals("configured-secret", resolver.resolve(ROW, "configured-secret", 32, LABEL, ENV));
        verify(mapper, never()).selectById(anyString());
    }

    @Test
    void loadsFromDatabaseWhenConfigBlank() {
        when(mapper.selectById(ROW)).thenReturn(new AuthSecret(ROW, "db-secret-value"));
        VcAuthSecretResolver resolver = new VcAuthSecretResolver(mapper);

        assertEquals("db-secret-value", resolver.resolve(ROW, "", 32, LABEL, ENV));
        verify(mapper, never()).insert(any(AuthSecret.class));
    }

    @Test
    void generatesAndPersistsOnFirstBoot() {
        when(mapper.selectById(ROW)).thenReturn(null);
        when(mapper.insert(any(AuthSecret.class))).thenReturn(1);
        VcAuthSecretResolver resolver = new VcAuthSecretResolver(mapper);

        String secret = resolver.resolve(ROW, "  ", 32, LABEL, ENV);
        byte[] decoded = Base64.getDecoder().decode(secret);
        assertEquals(32, decoded.length);
        ArgumentCaptor<AuthSecret> captor = ArgumentCaptor.forClass(AuthSecret.class);
        verify(mapper).insert(captor.capture());
        assertEquals(ROW, captor.getValue().getId());
        assertEquals(secret, captor.getValue().getSecretValue());
    }

    @Test
    void reloadsAfterInsertRace() {
        when(mapper.selectById(ROW))
                .thenReturn(null)
                .thenReturn(new AuthSecret(ROW, "winner-secret"));
        when(mapper.insert(any(AuthSecret.class))).thenThrow(new DuplicateKeyException("duplicate"));
        VcAuthSecretResolver resolver = new VcAuthSecretResolver(mapper);

        assertEquals("winner-secret", resolver.resolve(ROW, null, 32, LABEL, ENV));
    }

    @Test
    void failsFastWhenRaceLeavesNoRow() {
        when(mapper.selectById(ROW)).thenReturn(null);
        when(mapper.insert(any(AuthSecret.class))).thenThrow(new DuplicateKeyException("duplicate"));
        VcAuthSecretResolver resolver = new VcAuthSecretResolver(mapper);

        assertThrows(IllegalStateException.class,
                () -> resolver.resolve(ROW, null, 32, LABEL, ENV));
    }

    @Test
    void jwtRowIdConstant() {
        assertTrue(AuthConstants.JWT_SECRET_ROW_ID.length() > 0);
        assertEquals(32, AuthConstants.LLM_CRYPTO_SECRET_RANDOM_BYTES);
    }
}
