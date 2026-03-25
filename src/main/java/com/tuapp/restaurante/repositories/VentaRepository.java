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
}
