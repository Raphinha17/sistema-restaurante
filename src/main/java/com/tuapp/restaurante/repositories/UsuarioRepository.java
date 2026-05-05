package com.tuapp.restaurante.repositories;

import com.tuapp.restaurante.models.Usuario;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.List;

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

    java.util.Optional<Usuario> findByUsername(String username);

    /**
     * Busca todos los usuarios que están activos.
     */
    List<Usuario> findByActivoTrue();

    /**
     * Verifica si ya existe un usuario con ese username (para validación).
     */
    boolean existsByUsername(String username);

    long countByActivoTrue();
}
