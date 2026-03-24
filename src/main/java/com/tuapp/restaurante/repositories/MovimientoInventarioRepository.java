package com.tuapp.restaurante.repositories;

import com.tuapp.restaurante.models.MovimientoInventario;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface MovimientoInventarioRepository extends JpaRepository<MovimientoInventario, Long> {
    List<MovimientoInventario> findByInsumoIdOrderByFechaDesc(Long insumoId);
    
    List<MovimientoInventario> findTop10ByOrderByFechaDesc();
}
