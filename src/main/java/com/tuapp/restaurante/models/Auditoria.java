package com.tuapp.restaurante.models;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.time.LocalDateTime;

@Entity
@Table(name = "auditoria")
@Data
@NoArgsConstructor
public class Auditoria {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String usuario; // Quién lo hizo (o "SISTEMA")

    @Column(nullable = false)
    private String accion; // Ej: ELIMINAR_PRODUCTO, EDITAR_STOCK, VENTA_ALTA

    @Column(length = 2000)
    private String descripcion; // Detalles de lo ocurrido

    @Column(nullable = false)
    private LocalDateTime fecha;

    private String modulo; // Inventario, POS, Menú, etc.

    public Auditoria(String usuario, String modulo, String accion, String descripcion) {
        this.usuario = usuario;
        this.modulo = modulo;
        this.accion = accion;
        this.descripcion = descripcion;
        this.fecha = LocalDateTime.now();
    }
}
