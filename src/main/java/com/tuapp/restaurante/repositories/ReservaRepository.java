package com.tuapp.restaurante.repositories;

import com.tuapp.restaurante.models.Reserva;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface ReservaRepository extends JpaRepository<Reserva, Long> {
    
    // Buscar reservas entre fechas (para vista de calendario)
    List<Reserva> findByFechaHoraBetweenOrderByFechaHoraAsc(LocalDateTime start, LocalDateTime end);
    
    // Buscar reservas de un cliente
    List<Reserva> findByClienteIdOrderByFechaHoraDesc(Long clienteId);
    
    // Reservas pendientes/confirmadas a partir de ahora
    @Query("SELECT r FROM Reserva r WHERE r.fechaHora >= :ahora AND r.estado IN ('PENDIENTE', 'CONFIRMADA') ORDER BY r.fechaHora ASC")
    List<Reserva> findProximasActivas(LocalDateTime ahora);
    
    // Para validación de mesa ocupada (solapamiento simple)
    @Query("SELECT r FROM Reserva r WHERE r.mesa.id = :mesaId " +
           "AND r.estado IN ('CONFIRMADA', 'EN_CURSO') " +
           "AND r.fechaHora >= :desde AND r.fechaHora <= :hasta")
    List<Reserva> findConflictosMesa(Long mesaId, LocalDateTime desde, LocalDateTime hasta);

    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.transaction.annotation.Transactional
    @Query("UPDATE Reserva r SET r.mesa = null WHERE r.mesa.id = :mesaId")
    void desvincularMesa(Long mesaId);
}
