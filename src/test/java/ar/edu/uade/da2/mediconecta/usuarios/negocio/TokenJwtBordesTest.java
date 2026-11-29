package ar.edu.uade.da2.mediconecta.usuarios.negocio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

/** Los casos borde de TokenJwt: arranque, TTL configurable y claims incompletos con firma valida. */
class TokenJwtBordesTest {

    private final TokenJwt tokenJwt = new TokenJwt();
    private String secreto;

    @BeforeEach
    void configurar() {
        byte[] datos = new byte[32];
        new SecureRandom().nextBytes(datos);
        secreto = Base64.getUrlEncoder().withoutPadding().encodeToString(datos);
        tokenJwt.configurar(secreto);
    }

    @AfterEach
    void limpiarPropiedadDeTtl() {
        System.clearProperty(TokenJwt.PROPIEDAD_TTL);
    }

    @Test
    void alArrancarSinLaVariableDeEntornoFalla() {
        assumeTrue(System.getenv(TokenJwt.VARIABLE_SECRETO) == null);

        IllegalStateException excepcion = assertThrows(IllegalStateException.class, tokenJwt::inicializar);
        assertTrue(excepcion.getMessage().contains(TokenJwt.VARIABLE_SECRETO));
    }

    @Test
    void unSecretoEnBlancoNoArranca() {
        TokenJwt otro = new TokenJwt();
        assertThrows(IllegalStateException.class, () -> otro.configurar("   "));
    }

    @Test
    void elTtlSaleDeLaPropiedadDeSistema() {
        System.setProperty(TokenJwt.PROPIEDAD_TTL, " 120 ");

        assertEquals(120L, tokenJwt.ttlSegundos());
        long esperado = Instant.now().plusSeconds(120).getEpochSecond();
        assertTrue(Math.abs(tokenJwt.expiraEn() - esperado) <= 1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"  ", "una hora"})
    void unTtlVacioOInvalidoUsaElPorDefecto(String valor) {
        System.setProperty(TokenJwt.PROPIEDAD_TTL, valor);

        assertEquals(TokenJwt.TTL_POR_DEFECTO_SEGUNDOS, tokenJwt.ttlSegundos());
    }

    @Test
    void sinVencimientoEsInvalido() throws Exception {
        assertFalse(tokenJwt.verificar(firmado(new JWTClaimsSet.Builder()
                .subject("ana@test.com").claim("groups", List.of("PACIENTE")).build())).isPresent());
    }

    @Test
    void sinEmailOConEmailEnBlancoEsInvalido() throws Exception {
        assertFalse(tokenJwt.verificar(firmado(vigente().claim("groups", List.of("PACIENTE")).build())).isPresent());
        assertFalse(tokenJwt.verificar(firmado(vigente().subject("  ")
                .claim("groups", List.of("PACIENTE")).build())).isPresent());
    }

    @Test
    void conLaListaDeGruposVaciaEsInvalido() throws Exception {
        assertFalse(tokenJwt.verificar(firmado(vigente().subject("ana@test.com")
                .claim("groups", List.of()).build())).isPresent());
    }

    @Test
    void unTokenCompletoYVigenteEsValido() throws Exception {
        var claims = tokenJwt.verificar(firmado(vigente().subject("ana@test.com")
                .claim("groups", List.of("PACIENTE")).build()));

        assertEquals(new TokenJwt.ClaimsJwt("ana@test.com", "PACIENTE"), claims.orElseThrow());
    }

    private static JWTClaimsSet.Builder vigente() {
        return new JWTClaimsSet.Builder().expirationTime(Date.from(Instant.now().plusSeconds(300)));
    }

    private String firmado(JWTClaimsSet claims) throws Exception {
        SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
        jwt.sign(new MACSigner(secreto.getBytes(StandardCharsets.UTF_8)));
        return jwt.serialize();
    }
}
