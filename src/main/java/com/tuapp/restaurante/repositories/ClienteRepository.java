package com.tuapp.restaurante.repositories;

import com.tuapp.restaurante.models.Cliente;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ClienteRepository extends JpaRepository<Cliente, Long> {

    /** Clientes ordenados por puntos descendente (ranking de lealtad) */
    List<Cliente> findAllByOrderByPuntosDesc();

    /** Todos los clientes VIP */
    List<Cliente> findByTipo(String tipo);

    /** Clientes con saldo de crédito pendiente (deuda) */
    @Query("SELECT c FROM Cliente c WHERE c.limiteCredito > 0 AND c.saldoCredito < c.limiteCredito ORDER BY c.saldoCredito ASC")
    List<Cliente> findClientesConDeuda();

    /** Búsqueda por nombre o teléfono (útil en POS) */
    List<Cliente> findByNombreContainingIgnoreCaseOrTelefonoContaining(String nombre, String telefono);
}
