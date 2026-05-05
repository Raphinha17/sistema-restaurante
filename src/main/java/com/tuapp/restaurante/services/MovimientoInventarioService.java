package com.tuapp.restaurante.services;

import com.tuapp.restaurante.models.ConfiguracionSistema;
import com.tuapp.restaurante.models.Insumo;
import com.tuapp.restaurante.models.MovimientoInventario;
import com.tuapp.restaurante.repositories.InsumoRepository;
import com.tuapp.restaurante.repositories.MovimientoInventarioRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class MovimientoInventarioService {

    private final MovimientoInventarioRepository movimientoRepository;
    private final InsumoRepository insumoRepository;
    private final NotificacionService notificacionService;
    private final ConfiguracionService configuracionService;

    public MovimientoInventarioService(MovimientoInventarioRepository movimientoRepository, 
                                     InsumoRepository insumoRepository,
                                     NotificacionService notificacionService,
                                     ConfiguracionService configuracionService) {
        this.movimientoRepository = movimientoRepository;
        this.insumoRepository = insumoRepository;
        this.notificacionService = notificacionService;
        this.configuracionService = configuracionService;
    }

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
            insumo.setStockActual(insumo.getStockActual().add(movimiento.getCantidad()));
        }

        insumoRepository.save(insumo); 

        // Lógica de Alerta de Stock Bajo
        if (insumo.getStockActual().compareTo(insumo.getStockMinimo()) < 0) {
            String tel = configuracionService.obtener().getTelefono();
            if (tel != null && !tel.isEmpty()) {
                String mensaje = "⚠️ *ALERTA DE STOCK BAJO*\n\n" +
                                "El insumo *" + insumo.getNombre() + "* ha bajado de su nivel mínimo.\n" +
                                "Stock actual: " + insumo.getStockActual() + " " + insumo.getUnidadMedida() + "\n" +
                                "Stock mínimo: " + insumo.getStockMinimo() + " " + insumo.getUnidadMedida();
                notificacionService.enviarAlertaWhatsApp(tel, mensaje);
            }
        }

        return movimientoRepository.save(movimiento); 
    }
}
