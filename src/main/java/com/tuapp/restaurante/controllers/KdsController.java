package com.tuapp.restaurante.controllers;

import com.tuapp.restaurante.models.DetalleVenta;
import com.tuapp.restaurante.repositories.DetalleVentaRepository;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.Arrays;
import java.util.List;

@Controller
@RequestMapping("/kds")
public class KdsController {

    private final DetalleVentaRepository detalleVentaRepository;

    public KdsController(DetalleVentaRepository detalleVentaRepository) {
        this.detalleVentaRepository = detalleVentaRepository;
    }

    @GetMapping
    public String index(Model model) {
        // Obtenemos solo los tickets pendientes o en preparación
        List<DetalleVenta> pedidosPendientes = detalleVentaRepository.findByEstadoInOrderByVenta_FechaAsc(
                Arrays.asList("PENDIENTE", "PREPARANDO"));

        model.addAttribute("pedidos", pedidosPendientes);
        model.addAttribute("titulo", "Pantalla de Cocina (KDS)");
        return "kds/index";
    }

    @PostMapping("/actualizar-estado")
    public String actualizarEstado(@RequestParam Long id, @RequestParam String estado, RedirectAttributes flash) {
        try {
            DetalleVenta detalle = detalleVentaRepository.findById(id).orElseThrow();
            detalle.setEstado(estado);
            detalleVentaRepository.save(detalle);
            flash.addFlashAttribute("mensajeExito", "Estado actualizado a " + estado);
        } catch (Exception e) {
            flash.addFlashAttribute("mensajeError", "Error al actualizar estado.");
        }
        return "redirect:/kds";
    }
}
