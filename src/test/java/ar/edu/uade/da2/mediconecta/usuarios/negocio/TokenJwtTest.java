package ar.edu.uade.da2.mediconecta.usuarios.negocio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import com.nimbusds.jwt.SignedJWT;

/**
 * SCRUM-145. El secreto nunca es un string fijo en el fuente (lo marcaría
 * gitleaks, y además un secreto de test real que "parece" uno de producción
 * es justamente lo que no hay que commitear): se genera con SecureRandom en
 * cada test, igual que cualquier otra clave de uso único.
 */
class TokenJwtTest {

    private final TokenJwt tokenJwt = new TokenJwt();

    @AfterEach
    void limpiarPropiedadDeTtl() {
        System.clearProperty(TokenJwt.PROPIEDAD_TTL);
    }

    private static String secretoAlAzar(int bytes) {
        byte[] datos = new byte[bytes];
        new SecureRandom().nextBytes(datos);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(datos);
    }

    // ---- Arranque: la clave tiene que estar y ser suficiente -------------------

    @Test
    void sinLaVariableDeEntornoNoArranca() {
        IllegalStateException excepcion = assertThrows(IllegalStateException.class,
                () -> tokenJwt.configurar(null));
        assertTrue(excepcion.getMessage().contains(TokenJwt.VARIABLE_SECRETO));
    }

    @Test
    void conUnSecretoCortoNoArranca() {
        String corto = secretoAlAzar(16); // menos de los 32 bytes que exige HS256
        IllegalStateException excepcion = assertThrows(IllegalStateException.class,
                () -> tokenJwt.configurar(corto));
        assertTrue(excepcion.getMessage().contains("32"));
    }

    // ---- Emitir y verificar, el camino feliz -----------------------------------

    @Test
    void unTokenEmitidoSeVerificaYTraeElEmailYElRol() {
        tokenJwt.configurar(secretoAlAzar(32));

        String token = tokenJwt.emitir("paciente@mediconecta.com", "PACIENTE");

        var claims = tokenJwt.verificar(token);
        assertTrue(claims.isPresent());
        assertEquals("paciente@mediconecta.com", claims.get().email());
        assertEquals("PACIENTE", claims.get().rol());
    }

    @Test
    void elTokenDeclaraElEmisorYElVencimientoSegunElTtl() throws Exception {
        tokenJwt.configurar(secretoAlAzar(32));
        System.setProperty(TokenJwt.PROPIEDAD_TTL, "120");

        String token = tokenJwt.emitir("ana@mediconecta.com", "ADMINISTRADOR");

        JWTClaimsSet claims = SignedJWT.parse(token).getJWTClaimsSet();
        assertEquals("mediconecta", claims.getIssuer());
        long segundosHastaVencer = claims.getExpirationTime().toInstant().getEpochSecond()
                - claims.getIssueTime().toInstant().getEpochSecond();
        assertEquals(120L, segundosHastaVencer);
    }

    // ---- Lo que tiene que rechazar, sin lanzar nunca ---------------------------

    @Test
    void sinTokenEsInvalido() {
        tokenJwt.configurar(secretoAlAzar(32));

        assertFalse(tokenJwt.verificar(null).isPresent());
        assertFalse(tokenJwt.verificar("").isPresent());
        assertFalse(tokenJwt.verificar("   ").isPresent());
    }

    @Test
    void unTokenMalFormadoEsInvalido() {
        tokenJwt.configurar(secretoAlAzar(32));

        assertFalse(tokenJwt.verificar("esto-no-es-un-jwt").isPresent());
        assertFalse(tokenJwt.verificar("solo.dospartes").isPresent());
    }

    @Test
    void unTokenVencidoEsInvalido() {
        tokenJwt.configurar(secretoAlAzar(32));
        System.setProperty(TokenJwt.PROPIEDAD_TTL, "-5"); // ya vencido al emitirlo

        String token = tokenJwt.emitir("paciente@mediconecta.com", "PACIENTE");

        assertFalse(tokenJwt.verificar(token).isPresent());
    }

    @Test
    void unTokenConLaFirmaAlteradaEsInvalido() {
        tokenJwt.configurar(secretoAlAzar(32));
        String token = tokenJwt.emitir("paciente@mediconecta.com", "PACIENTE");
        String cabeza = token.substring(0, token.lastIndexOf('.') + 1);
        String firma = token.substring(token.lastIndexOf('.') + 1);
        char primero = firma.charAt(0);
        String firmaAlterada = (primero == 'X' ? 'Y' : 'X') + firma.substring(1);

        assertFalse(tokenJwt.verificar(cabeza + firmaAlterada).isPresent());
    }

    @Test
    void unTokenFirmadoConOtraClaveEsInvalido() {
        tokenJwt.configurar(secretoAlAzar(32));
        TokenJwt otroEmisor = new TokenJwt();
        otroEmisor.configurar(secretoAlAzar(32)); // otra clave, nunca la misma al azar

        String tokenAjeno = otroEmisor.emitir("paciente@mediconecta.com", "PACIENTE");

        assertFalse(tokenJwt.verificar(tokenAjeno).isPresent());
    }

    @Test
    void unTokenConAlgNoneEsInvalido() {
        tokenJwt.configurar(secretoAlAzar(32));
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .subject("paciente@mediconecta.com")
                .claim("groups", List.of("PACIENTE"))
                .issuer("mediconecta")
                .expirationTime(Date.from(Instant.now().plusSeconds(300)))
                .build();
        String tokenSinFirma = new PlainJWT(claims).serialize();

        assertFalse(tokenJwt.verificar(tokenSinFirma).isPresent());
    }

    @Test
    void unTokenConUnAlgoritmoDistintoDeHs256EsInvalido() throws Exception {
        tokenJwt.configurar(secretoAlAzar(32));
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .subject("paciente@mediconecta.com")
                .claim("groups", List.of("PACIENTE"))
                .issuer("mediconecta")
                .expirationTime(Date.from(Instant.now().plusSeconds(300)))
                .build();
        // HS384 pide al menos 48 bytes de clave; firmado con una clave propia,
        // ajena a la de tokenJwt, para que lo unico que se este probando sea
        // que el algoritmo del header se rechaza antes de llegar a verificar la firma.
        SignedJWT jwtHs384 = new SignedJWT(new JWSHeader(JWSAlgorithm.HS384), claims);
        jwtHs384.sign(new MACSigner(secretoAlAzar(48).getBytes()));

        assertFalse(tokenJwt.verificar(jwtHs384.serialize()).isPresent());
    }

    @Test
    void sinGruposEsInvalidoAunqueLaFirmaSeaValida() throws Exception {
        String secreto = secretoAlAzar(32);
        tokenJwt.configurar(secreto);
        JWTClaimsSet sinGrupos = new JWTClaimsSet.Builder()
                .subject("paciente@mediconecta.com")
                .issuer("mediconecta")
                .expirationTime(Date.from(Instant.now().plusSeconds(300)))
                .build();
        SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), sinGrupos);
        jwt.sign(new MACSigner(secreto.getBytes()));

        assertFalse(tokenJwt.verificar(jwt.serialize()).isPresent());
    }
}
