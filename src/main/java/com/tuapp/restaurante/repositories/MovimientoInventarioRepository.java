package com.tuapp.restaurante.repositories;

import com.tuapp.restaurante.models.MovimientoInventario;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface MovimientoInventarioRepository extends JpaRepository<MovimientoInventario, Long> {
    List<MovimientoInventario> findByInsumoIdOrderByFechaDesc(Long insumoId);
    
    List<MovimientoInventario> findTop10ByOrderByFechaDesc();

    List<MovimientoInventario> findByInsumoIdAndTipoMovimientoInAndFechaAfter(Long insumoId, List<String> tipos, java.time.LocalDateTime desde);

    @org.springframework.data.jpa.repository.Query("SELECT m FROM MovimientoInventario m WHERE m.tipoMovimiento = 'MERMA' AND m.fecha >= :desde ORDER BY m.fecha DESC")
    List<MovimientoInventario> findMermasDesde(@org.springframework.data.repository.query.Param("desde") java.time.LocalDateTime desde);
}
