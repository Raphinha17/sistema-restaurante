package com.tuapp.restaurante.repositories;

import com.tuapp.restaurante.models.Venta;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface VentaRepository extends JpaRepository<Venta, Long> {
    List<Venta> findByOrderByFechaDesc();
    List<Venta> findByFechaBetweenOrderByFechaDesc(LocalDateTime start, LocalDateTime end);

    @org.springframework.data.jpa.repository.Query("SELECT v FROM Venta v WHERE dayOfWeek(v.fecha) = :diaSemana AND v.fecha >= :desde")
    List<Venta> findByDiaSemanaAndFechaAfter(@org.springframework.data.repository.query.Param("diaSemana") int diaSemana, @org.springframework.data.repository.query.Param("desde") LocalDateTime desde);
}
