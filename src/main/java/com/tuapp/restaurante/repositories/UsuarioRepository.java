package com.tuapp.restaurante.repositories;

import com.tuapp.restaurante.models.Usuario;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/**
 * Repositorio JPA para la entidad Usuario.
 *
 * @Repository → Marca esta interfaz como componente de acceso a datos.
 * JpaRepository<Usuario, Long> provee automáticamente:
 *   - findAll(), findById(), save(), deleteById(), count(), etc.
 *
 * Spring Data JPA genera la implementación en tiempo de ejecución.
 */
@Repository
public interface UsuarioRepository extends JpaRepository<Usuario, Long> {

    /**
     * Spring Data JPA deriva la consulta del nombre del método:
     * SELECT * FROM usuario WHERE username = ?
     */
    Optional<Usuario> findByUsername(String username);

    /**
     * Verifica si ya existe un usuario con ese username (para validación).
     */
    boolean existsByUsername(String username);
}
