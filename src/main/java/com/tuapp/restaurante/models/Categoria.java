package com.tuapp.restaurante.models;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;

/**
 * Entidad JPA que mapea la tabla 'categoria' en PostgreSQL.
 * Representa las categorías de ingredientes o productos del restaurante.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "categoria")
public class Categoria {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @NotBlank(message = "El nombre de la categoría es obligatorio")
    @Size(max = 100, message = "El nombre no puede exceder 100 caracteres")
    @Column(name = "nombre", nullable = false, length = 100)
    private String nombre;

    /**
     * @Lob → Para campos de texto largo (TEXT en PostgreSQL).
     * Es opcional aquí, pero columnDefinition = "TEXT" es más explícito.
     */
    @Column(name = "descripcion", columnDefinition = "TEXT")
    private String descripcion;
}
