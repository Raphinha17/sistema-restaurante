package com.tuapp.restaurante.controllers;

import com.tuapp.restaurante.models.Insumo;
import com.tuapp.restaurante.models.MovimientoInventario;
import com.tuapp.restaurante.services.InsumoService;
import com.tuapp.restaurante.services.MovimientoInventarioService;
import com.tuapp.restaurante.services.ReporteService;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Controller
@RequestMapping("/reportes")
@RequiredArgsConstructor
public class ReporteController {

    private final ReporteService reporteService;
    private final InsumoService insumoService;
    private final MovimientoInventarioService movimientoService;

    @GetMapping("/insumos/pdf")
    public void exportInsumosToPdf(HttpServletResponse response) throws IOException {
        response.setContentType("application/pdf");
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm");
        String currentDateTime = LocalDateTime.now().format(formatter);
        String headerKey = "Content-Disposition";
        String headerValue = "attachment; filename=inventario_" + currentDateTime + ".pdf";
        response.setHeader(headerKey, headerValue);

        List<Insumo> listInsumos = insumoService.listarTodos();
        reporteService.generarPdfInsumos(listInsumos, response);
    }

    @GetMapping("/movimientos/pdf")
    public void exportMovimientosToPdf(HttpServletResponse response) throws IOException {
        response.setContentType("application/pdf");
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm");
        String currentDateTime = LocalDateTime.now().format(formatter);
        String headerKey = "Content-Disposition";
        String headerValue = "attachment; filename=movimientos_" + currentDateTime + ".pdf";
        response.setHeader(headerKey, headerValue);

        List<MovimientoInventario> listMovs = movimientoService.listarTodos();
        reporteService.generarPdfMovimientos(listMovs, response);
    }
}
