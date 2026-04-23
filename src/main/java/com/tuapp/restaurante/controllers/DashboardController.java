package com.tuapp.restaurante.controllers;

import com.tuapp.restaurante.models.*;
import com.tuapp.restaurante.repositories.*;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

@Controller
public class DashboardController {

    private final ProductoRepository productoRepository;
    private final InsumoRepository insumoRepository;
    private final MovimientoInventarioRepository movimientoRepository;
    private final VentaRepository ventaRepository;
    private final GastoRepository gastoRepository;
    private final DetalleVentaRepository detalleVentaRepository;

    public DashboardController(ProductoRepository productoRepository, 
                               InsumoRepository insumoRepository, 
                               MovimientoInventarioRepository movimientoRepository, 
                               VentaRepository ventaRepository, 
                               GastoRepository gastoRepository,
                               DetalleVentaRepository detalleVentaRepository) {
        this.productoRepository = productoRepository;
        this.insumoRepository = insumoRepository;
        this.movimientoRepository = movimientoRepository;
        this.ventaRepository = ventaRepository;
        this.gastoRepository = gastoRepository;
        this.detalleVentaRepository = detalleVentaRepository;
    }

    @GetMapping("/dashboard")
    public String dashboard(Model model) {
        long totalProductos = productoRepository.countByActivoTrue();
        List<Insumo> insumosCriticos = insumoRepository.findInsumosConStockCritico();
        List<MovimientoInventario> ultimosMovimientos = movimientoRepository.findTop10ByOrderByFechaDesc();

        // Finanzas Generales
        BigDecimal totalVentas = ventaRepository.findAll().stream()
                .map(v -> v.getTotal() != null ? v.getTotal() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        
        BigDecimal totalGastos = gastoRepository.findByActivoTrue().stream()
                .map(Gasto::getMonto)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal utilidad = totalVentas.subtract(totalGastos);

        // --- DATOS PARA GRÁFICOS ---
        LocalDateTime sieteDiasAtras = LocalDateTime.now().minusDays(7).withHour(0).withMinute(0).withSecond(0);
        List<Venta> ventasRecientes = ventaRepository.findByFechaBetweenOrderByFechaDesc(sieteDiasAtras, LocalDateTime.now());

        // 1. Ventas últimos 7 días
        Map<LocalDate, BigDecimal> ventasPorDia = ventasRecientes.stream()
                .collect(Collectors.groupingBy(
                        v -> v.getFecha().toLocalDate(),
                        TreeMap::new,
                        Collectors.reducing(BigDecimal.ZERO, Venta::getTotal, BigDecimal::add)
                ));
        
        List<String> labelsVentas = new ArrayList<>();
        List<BigDecimal> dataVentas = new ArrayList<>();
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("dd MMM");
        
        for (int i = 6; i >= 0; i--) {
            LocalDate d = LocalDate.now().minusDays(i);
            labelsVentas.add(d.format(fmt));
            dataVentas.add(ventasPorDia.getOrDefault(d, BigDecimal.ZERO));
        }

        // 2. Top 5 Productos (Basado en cantidad vendida)
        Map<String, Long> productosTop = ventasRecientes.stream()
                .flatMap(v -> v.getDetalles().stream())
                .collect(Collectors.groupingBy(
                        d -> d.getProducto().getNombre(),
                        Collectors.summingLong(DetalleVenta::getCantidad)
                ));

        List<String> labelsTopProd = productosTop.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
                .limit(5)
                .map(Map.Entry::getKey)
                .collect(Collectors.toList());

        List<Long> dataTopProd = labelsTopProd.stream()
                .map(productosTop::get)
                .collect(Collectors.toList());

        // Atributos base
        model.addAttribute("totalProductos", totalProductos);
        model.addAttribute("insumosCriticos", insumosCriticos);
        model.addAttribute("ultimosMovimientos", ultimosMovimientos);
        model.addAttribute("totalVentas", totalVentas);
        model.addAttribute("totalGastos", totalGastos);
        model.addAttribute("utilidad", utilidad);

        // Atributos Gráficos
        model.addAttribute("chartLabelsVentas", labelsVentas);
        model.addAttribute("chartDataVentas", dataVentas);
        model.addAttribute("chartLabelsTopProd", labelsTopProd);
        model.addAttribute("chartDataTopProd", dataTopProd);

        return "dashboard";
    }
}
