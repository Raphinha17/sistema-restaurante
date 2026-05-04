package com.tuapp.restaurante.services;

import com.tuapp.restaurante.models.Insumo;
import com.tuapp.restaurante.models.MovimientoInventario;
import com.tuapp.restaurante.repositories.InsumoRepository;
import com.tuapp.restaurante.repositories.MovimientoInventarioRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class MovimientoInventarioService {


    public MovimientoInventarioService(MovimientoInventarioRepository movimientoRepository, InsumoRepository insumoRepository) {
        this.movimientoRepository = movimientoRepository;
        this.insumoRepository = insumoRepository;
    }

    private final MovimientoInventarioRepository movimientoRepository;
    private final InsumoRepository insumoRepository;

    @Transactional(readOnly = true)
    public List<MovimientoInventario> listarTodos() {
        return movimientoRepository.findAll();
    }

    @Transactional(readOnly = true)
    public List<MovimientoInventario> listarPorInsumo(Long insumoId) {
        return movimientoRepository.findByInsumoIdOrderByFechaDesc(insumoId);
    }

    @Transactional
    public MovimientoInventario registrarMovimiento(MovimientoInventario movimiento) {
        Insumo insumo = insumoRepository.findById(movimiento.getInsumo().getId())
                .orElseThrow(() -> new IllegalArgumentException("Insumo no encontrado"));

        // Se actualiza el stock dependiendo del tipo de movimiento
        if ("ENTRADA".equalsIgnoreCase(movimiento.getTipoMovimiento())) {
            insumo.setStockActual(insumo.getStockActual().add(movimiento.getCantidad()));
        } else if ("SALIDA".equalsIgnoreCase(movimiento.getTipoMovimiento()) || "MERMA".equalsIgnoreCase(movimiento.getTipoMovimiento())) {
            insumo.setStockActual(insumo.getStockActual().subtract(movimiento.getCantidad()));
        } else if ("AJUSTE".equalsIgnoreCase(movimiento.getTipoMovimiento())) {
            // Un ajuste podría ser sumar o restar, pero para este caso el "ajuste" lo
            // tomaremos con el signo que traiga la cantidad
            insumo.setStockActual(insumo.getStockActual().add(movimiento.getCantidad()));
        }

        insumoRepository.save(insumo); // Guarda el nuevo stock
        return movimientoRepository.save(movimiento); // Guarda el historial de movimiento
    }
}
