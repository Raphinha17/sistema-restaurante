package com.tuapp.restaurante.models;

import jakarta.persistence.*;
import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "clientes")
@Data
public class Cliente {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String nombre;

    private String email;
    private String telefono;

    /**
     * Tipo de cliente: NORMAL o VIP.
     * Los clientes VIP tienen acceso a crédito diferido (cuentas corrientes).
     */
    @Column(nullable = false)
    private String tipo = "NORMAL"; // NORMAL, VIP

    /**
     * Sistema de puntos de lealtad.
     * Cada compra puede otorgar puntos canjeables por descuentos.
     */
    @Column(nullable = false)
    private Integer puntos = 0;

    /**
     * Crédito disponible para clientes VIP (cuanto les queda por usar).
     * Se va reduciendo conforme consumen a crédito.
     */
    @Column(precision = 10, scale = 2, nullable = false)
    private BigDecimal saldoCredito = BigDecimal.ZERO;

    /**
     * Límite máximo de crédito que el restaurante otorga al cliente VIP.
     * El dueño lo configura por cliente.
     */
    @Column(precision = 10, scale = 2, nullable = false)
    private BigDecimal limiteCredito = BigDecimal.ZERO;

    /**
     * Total acumulado que el cliente ha gastado en el restaurante (para métricas).
     */
    @Column(precision = 12, scale = 2, nullable = false)
    private BigDecimal totalGastado = BigDecimal.ZERO;

    /**
     * Fecha de registro del cliente.
     */
    @Column(nullable = false)
    private LocalDateTime fechaRegistro;

    @PrePersist
    public void prePersist() {
        if (fechaRegistro == null) {
            fechaRegistro = LocalDateTime.now();
        }
    }
}
