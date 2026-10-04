package com.tuapp.restaurante.repositories;

import com.tuapp.restaurante.models.InventoryPurchasePresentation;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface InventoryPurchasePresentationRepository extends JpaRepository<InventoryPurchasePresentation, Long> {
    List<InventoryPurchasePresentation> findByInsumoIdAndEstado(Long insumoId, InventoryPurchasePresentation.Status estado);
}
