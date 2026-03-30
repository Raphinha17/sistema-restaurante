package com.tuapp.restaurante.controllers;

import com.tuapp.restaurante.models.Insumo;
import com.tuapp.restaurante.models.MovimientoInventario;
import com.tuapp.restaurante.repositories.InsumoRepository;
import com.tuapp.restaurante.repositories.MovimientoInventarioRepository;
import com.tuapp.restaurante.repositories.ProductoRepository;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import java.util.List;

@Controller
public class DashboardController {


    public DashboardController(ProductoRepository productoRepository, InsumoRepository insumoRepository, MovimientoInventarioRepository movimientoRepository, com.tuapp.restaurante.repositories.VentaRepository ventaRepository, com.tuapp.restaurante.repositories.GastoRepository gastoRepository) {
        this.productoRepository = productoRepository;
        this.insumoRepository = insumoRepository;
        this.movimientoRepository = movimientoRepository;
        this.ventaRepository = ventaRepository;
        this.gastoRepository = gastoRepository;
    }

    private final ProductoRepository productoRepository;
    private final InsumoRepository insumoRepository;
    private final MovimientoInventarioRepository movimientoRepository;
    private final com.tuapp.restaurante.repositories.VentaRepository ventaRepository;
    private final com.tuapp.restaurante.repositories.GastoRepository gastoRepository;

    @GetMapping("/dashboard")
    public String dashboard(Model model) {
        long totalProductos = productoRepository.countByActivoTrue();
        List<Insumo> insumosCriticos = insumoRepository.findInsumosConStockCritico();
        List<MovimientoInventario> ultimosMovimientos = movimientoRepository.findTop10ByOrderByFechaDesc();

        // Finanzas
        java.math.BigDecimal totalVentas = ventaRepository.findAll().stream()
                .map(v -> v.getTotal() != null ? v.getTotal() : java.math.BigDecimal.ZERO)
                .reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add);
        
        java.math.BigDecimal totalGastos = gastoRepository.findByActivoTrue().stream()
                .map(com.tuapp.restaurante.models.Gasto::getMonto)
                .reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add);

        java.math.BigDecimal utilidad = totalVentas.subtract(totalGastos);

        model.addAttribute("totalProductos", totalProductos);
        model.addAttribute("insumosCriticos", insumosCriticos);
        model.addAttribute("ultimosMovimientos", ultimosMovimientos);
        
        model.addAttribute("totalVentas", totalVentas);
        model.addAttribute("totalGastos", totalGastos);
        model.addAttribute("utilidad", utilidad);

        return "dashboard";
    }
}
