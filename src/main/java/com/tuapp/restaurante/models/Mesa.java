package com.tuapp.restaurante.models;

import jakarta.persistence.*;
import lombok.Data;
import java.time.LocalDateTime;

@Entity
@Table(name = "mesas")
@Data
public class Mesa {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private Integer numero;

    @Column(nullable = false)
    private Integer capacidad = 4;

    /**
     * LIBRE → disponible para sentarse.
     * OCUPADA → hay clientes, cuenta abierta.
     * SUCIA → clientes se fueron, pendiente de limpieza.
     * RESERVADA → reservación futura.
     */
    @Column(nullable = false)
    private String estado = "LIBRE";

    /** Zona del restaurante (Interior, Terraza, Bar, etc.) */
    private String zona;

    /** Momento en que se abrió la cuenta actual */
    private LocalDateTime horaApertura;

    /** Nombre del mozo/cajero que abrió la cuenta */
    private String mozo;

    /** Referencia a la Venta asociada cuando se cierra la cuenta */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "venta_id")
    private Venta ventaActual;
}
