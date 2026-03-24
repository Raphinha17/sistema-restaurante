package com.tuapp.restaurante.repositories;

import com.tuapp.restaurante.models.Insumo;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.List;

@Repository
public interface InsumoRepository extends JpaRepository<Insumo, Long> {

    // Método solicitado para comparar con un valor fijo
    List<Insumo> findByStockActualLessThanEqual(BigDecimal stockMinimo);

    // Método óptimo para comparar interno entre las columnas
    @Query("SELECT i FROM Insumo i WHERE i.stockActual <= i.stockMinimo AND i.stockMinimo > 0")
    List<Insumo> findInsumosConStockCritico();
}
