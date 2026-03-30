package com.tuapp.restaurante.repositories;

import com.tuapp.restaurante.models.Gasto;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface GastoRepository extends JpaRepository<Gasto, Long> {
    List<Gasto> findByActivoTrue();
    List<Gasto> findByActivoTrueOrderByFechaDesc();

    List<Gasto> findByActivoTrueAndFechaBetweenOrderByFechaDesc(LocalDateTime start, LocalDateTime end);
}
