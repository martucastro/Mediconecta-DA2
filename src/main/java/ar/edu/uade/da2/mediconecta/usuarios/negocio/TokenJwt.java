package ar.edu.uade.da2.mediconecta.usuarios.negocio;

import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

import jakarta.annotation.PostConstruct;
import jakarta.ejb.Singleton;
import jakarta.ejb.Startup;

/**
 * Emite y verifica el JWT de sesion (SCRUM-145), con Nimbus JOSE+JWT en vez
 * de criptografia propia: un email con comillas o barras, por ejemplo, no
 * puede inyectarse en el JSON de los claims porque Nimbus lo escapa al
 * serializar, en vez de confiar en una concatenacion de strings a mano.
 *
 * La clave sale de MEDICONECTA_JWT_SECRETO, nunca del codigo. HS256 (RFC 7518
 * seccion 3.2) exige una clave de al menos 256 bits: con menos de 32 bytes,
 * o sin la variable, el @PostConstruct de este @Singleton @Startup lanza y el
 * despliegue falla, en vez de arrancar firmando con una clave debil o
 * adivinable. El valor no se loguea en ningun caso, ni siquiera en el mensaje
 * de error.
 *
 * El algoritmo se fija en el codigo, no en lo que diga el token: el header
 * tiene que declarar exactamente HS256 (SignedJWT.parse ya rechaza
 * "alg":"none" porque esa cabecera es la de un JWT no firmado, no la de un
 * JWS) y, aunque alguien lograra poner "HS256" en el header con una firma de
 * otro origen, MACVerifier la recalcula con la clave propia y tiene que
 * coincidir exactamente (comparacion en tiempo constante, dentro de la
 * libreria). No hay rama que "acepte lo que diga alg".
 */
@Singleton
@Startup
public class TokenJwt {

    private static final Logger LOGGER = Logger.getLogger(TokenJwt.class.getName());

    static final String VARIABLE_SECRETO = "MEDICONECTA_JWT_SECRETO";
    static final int MINIMO_BYTES_SECRETO = 32;
    static final String PROPIEDAD_TTL = "mediconecta.jwt.ttlSegundos";
    static final long TTL_POR_DEFECTO_SEGUNDOS = 3600L;

    private static final String EMISOR = "mediconecta";
    private static final String CLAIM_GRUPOS = "groups";

    private MACSigner firmador;
    private MACVerifier verificador;

    @PostConstruct
    void inicializar() {
        configurar(System.getenv(VARIABLE_SECRETO));
    }

    /**
     * Separado de @PostConstruct para que los tests puedan pasar un secreto
     * propio (generado con SecureRandom) sin depender de una variable real
     * del entorno del proceso de test.
     */
    void configurar(String secreto) {
        if (secreto == null || secreto.isBlank()) {
            throw new IllegalStateException(VARIABLE_SECRETO + " no esta definida. Hace falta para firmar y "
                    + "verificar los JWT de sesion: al menos " + MINIMO_BYTES_SECRETO + " bytes, para HS256.");
        }
        byte[] bytes = secreto.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < MINIMO_BYTES_SECRETO) {
            throw new IllegalStateException(VARIABLE_SECRETO + " tiene " + bytes.length + " bytes; HS256 exige "
                    + "al menos " + MINIMO_BYTES_SECRETO + " (RFC 7518 seccion 3.2).");
        }
        try {
            firmador = new MACSigner(bytes);
            verificador = new MACVerifier(bytes);
        } catch (JOSEException clavePocoApta) {
            throw new IllegalStateException(
                    "No se pudo inicializar la firma JWT a partir de " + VARIABLE_SECRETO + ".", clavePocoApta);
        }
    }

    /** El JWT de sesion: sub = email, groups = [rol], iat, exp, iss = "mediconecta". */
    public String emitir(String email, String rol) {
        Instant ahora = Instant.now();
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .subject(email)
                .claim(CLAIM_GRUPOS, List.of(rol))
                .issuer(EMISOR)
                .issueTime(Date.from(ahora))
                .expirationTime(Date.from(ahora.plusSeconds(ttlSegundos())))
                .build();
        SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
        try {
            jwt.sign(firmador);
        } catch (JOSEException noDeberiaPasar) {
            // firmador ya se probo valido en el arranque (configurar()): si firmar
            // fallara aca seria un bug de la libreria, no un dato de entrada.
            throw new IllegalStateException("No se pudo firmar el JWT de sesion.", noDeberiaPasar);
        }
        return jwt.serialize();
    }

    /** Hasta cuando vence un token emitido ahora mismo, en epoch seconds. */
    public long expiraEn() {
        return Instant.now().plusSeconds(ttlSegundos()).getEpochSecond();
    }

    public long ttlSegundos() {
        String valor = System.getProperty(PROPIEDAD_TTL);
        if (valor == null || valor.isBlank()) {
            return TTL_POR_DEFECTO_SEGUNDOS;
        }
        try {
            return Long.parseLong(valor.trim());
        } catch (NumberFormatException formatoInvalido) {
            LOGGER.log(Level.WARNING, "Valor invalido para {0}: ''{1}''. Se usa {2}.",
                    new Object[] { PROPIEDAD_TTL, valor, TTL_POR_DEFECTO_SEGUNDOS });
            return TTL_POR_DEFECTO_SEGUNDOS;
        }
    }

    /**
     * Verifica firma, algoritmo y vencimiento (margen 0: vencido significa
     * vencido). Nunca lanza para un token invalido: igual que
     * AutenticacionBasica trataba una credencial malformada, cualquier falla
     * (formato roto, alg distinto de HS256, firma que no coincide, vencido,
     * o sin los claims esperados) vuelve como Optional vacio, no como
     * excepcion.
     */
    public Optional<ClaimsJwt> verificar(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        try {
            SignedJWT jwt = SignedJWT.parse(token);
            if (!JWSAlgorithm.HS256.equals(jwt.getHeader().getAlgorithm())) {
                return Optional.empty();
            }
            if (!jwt.verify(verificador)) {
                return Optional.empty();
            }
            JWTClaimsSet claims = jwt.getJWTClaimsSet();
            Date vencimiento = claims.getExpirationTime();
            if (vencimiento == null || !vencimiento.toInstant().isAfter(Instant.now())) {
                return Optional.empty();
            }
            String email = claims.getSubject();
            List<String> grupos = claims.getStringListClaim(CLAIM_GRUPOS);
            if (email == null || email.isBlank() || grupos == null || grupos.isEmpty()) {
                return Optional.empty();
            }
            return Optional.of(new ClaimsJwt(email, grupos.get(0)));
        } catch (ParseException | JOSEException | IllegalArgumentException invalido) {
            return Optional.empty();
        }
    }

    public record ClaimsJwt(String email, String rol) {
    }
}
