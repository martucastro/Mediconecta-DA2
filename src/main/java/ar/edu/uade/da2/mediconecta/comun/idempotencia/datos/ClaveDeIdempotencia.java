package ar.edu.uade.da2.mediconecta.comun.idempotencia.datos;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/**
 * Una Idempotency-Key ya usada y la respuesta que se devolvio (SCRUM-141).
 *
 * La restriccion UNIQUE (usuario, clave) es la que hace segura la
 * idempotencia ante pedidos simultaneos: el segundo INSERT con la misma clave
 * espera a que termine la transaccion del primero y despues falla, en vez de
 * ejecutar la operacion dos veces. La clave es por usuario: dos pacientes
 * pueden generar la misma por casualidad sin pisarse.
 *
 * No se guarda el cuerpo del pedido sino su huella (SHA-256): alcanza para
 * saber si un reintento trae los mismos datos, y no deja en la base datos
 * sensibles como el token del medio de pago.
 */
@Entity
@Table(name = "claves_idempotencia",
        uniqueConstraints = @UniqueConstraint(name = "uk_claves_idempotencia_usuario_clave",
                columnNames = { "usuario", "clave" }))
public class ClaveDeIdempotencia {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // Email del usuario autenticado: es el nombre del caller principal.
    @Column(nullable = false, length = 255)
    private String usuario;

    @Column(nullable = false, length = 100)
    private String clave;

    // SHA-256 en hexadecimal de la operacion y sus datos.
    @Column(nullable = false, length = 64)
    private String huella;

    @Column(nullable = false)
    private LocalDateTime creada;

    // La respuesta se completa al final de la misma transaccion que inserto la
    // fila. Nunca se ve una fila sin respuesta: si la operacion falla, el
    // rollback se lleva la fila entera.
    private Integer estadoHttp;

    @Column(columnDefinition = "text")
    private String cuerpo;

    @Column(length = 40)
    private String etag;

    // Constructor vacio (obligatorio para JPA)
    public ClaveDeIdempotencia() {
    }

    public ClaveDeIdempotencia(String usuario, String clave, String huella, LocalDateTime creada) {
        this.usuario = usuario;
        this.clave = clave;
        this.huella = huella;
        this.creada = creada;
    }

    public void registrarRespuesta(int estadoHttp, String cuerpo, String etag) {
        this.estadoHttp = estadoHttp;
        this.cuerpo = cuerpo;
        this.etag = etag;
    }

    public Long getId() {
        return id;
    }

    public String getUsuario() {
        return usuario;
    }

    public String getClave() {
        return clave;
    }

    public String getHuella() {
        return huella;
    }

    public LocalDateTime getCreada() {
        return creada;
    }

    public Integer getEstadoHttp() {
        return estadoHttp;
    }

    public String getCuerpo() {
        return cuerpo;
    }

    public String getEtag() {
        return etag;
    }
}
