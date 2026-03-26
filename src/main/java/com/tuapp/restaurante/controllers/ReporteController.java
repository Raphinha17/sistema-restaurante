package com.tuapp.restaurante.controllers;

import com.tuapp.restaurante.models.Venta;
import com.tuapp.restaurante.repositories.VentaRepository;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

@Controller
@RequestMapping("/reportes")
public class ReporteController {


    public ReporteController(VentaRepository ventaRepository, com.tuapp.restaurante.repositories.InsumoRepository insumoRepository) {
        this.ventaRepository = ventaRepository;
        this.insumoRepository = insumoRepository;
    }

    private final VentaRepository ventaRepository;
    private final com.tuapp.restaurante.repositories.InsumoRepository insumoRepository;

    @GetMapping("/insumos/pdf")
    public String reporteInventario(Model model) {
        model.addAttribute("insumos", insumoRepository.findAll());
        model.addAttribute("titulo", "Reporte de Existencias");
        model.addAttribute("fechaActual", LocalDate.now());
        return "reportes/inventario_pdf";
    }

    @GetMapping
    public String index(@RequestParam(value = "fecha", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fecha, Model model) {
        if (fecha == null) fecha = LocalDate.now();

        LocalDateTime inicio = fecha.atStartOfDay();
        LocalDateTime fin = fecha.atTime(LocalTime.MAX);

        List<Venta> ventas = ventaRepository.findByFechaBetweenOrderByFechaDesc(inicio, fin);
        
        BigDecimal totalRecaudado = ventas.stream()
                .map(v -> v.getTotal() != null ? v.getTotal() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        model.addAttribute("ventas", ventas);
        model.addAttribute("totalRecaudado", totalRecaudado);
        model.addAttribute("fechaSeleccionada", fecha);
        model.addAttribute("titulo", "Reporte de Ventas");

        return "reportes/index";
    }
}
