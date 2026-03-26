package com.tuapp.restaurante.repositories;

import com.tuapp.restaurante.models.CorteCaja;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface CorteCajaRepository extends JpaRepository<CorteCaja, Long> {
    List<CorteCaja> findAllByOrderByFechaAperturaDesc();
    Optional<CorteCaja> findFirstByEstadoOrderByFechaAperturaDesc(String estado);
    List<CorteCaja> findByFechaAperturaBetween(LocalDateTime start, LocalDateTime end);
}
