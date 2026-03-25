package com.tuapp.restaurante.models;

import jakarta.persistence.*;
import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Entity
@Table(name = "ventas")
@Data
public class Venta {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private LocalDateTime fecha;

    @Column(nullable = false)
    private BigDecimal total;

    // --- Métodos de Pago ---
    @Column(nullable = true)
    private String metodoPago = "EFECTIVO"; // EFECTIVO, TARJETA, MIXTO

    @Column(precision = 10, scale = 2)
    private BigDecimal montoEfectivo = BigDecimal.ZERO;

    @Column(precision = 10, scale = 2)
    private BigDecimal montoTarjeta = BigDecimal.ZERO;

    @Column(precision = 10, scale = 2)
    private BigDecimal cambio = BigDecimal.ZERO;

    @ManyToOne
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    @OneToMany(mappedBy = "venta", cascade = CascadeType.ALL)
    private List<DetalleVenta> detalles;
}
