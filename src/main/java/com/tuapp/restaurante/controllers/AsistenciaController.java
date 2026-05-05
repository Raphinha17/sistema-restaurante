package com.tuapp.restaurante.controllers;

import com.tuapp.restaurante.services.AsistenciaService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/asistencia")
public class AsistenciaController {

    private final AsistenciaService asistenciaService;

    public AsistenciaController(AsistenciaService asistenciaService) {
        this.asistenciaService = asistenciaService;
    }

    // Pantalla pública para empleados
    @GetMapping("/reloj")
    public String relojAsistencia() {
        return "asistencia/reloj";
    }

    @PostMapping("/reloj")
    public String registrarAsistencia(@RequestParam("pin") String pin, RedirectAttributes flash) {
        try {
            String mensaje = asistenciaService.registrarAsistenciaPorPin(pin);
            flash.addFlashAttribute("mensajeExito", mensaje);
        } catch (RuntimeException e) {
            flash.addFlashAttribute("mensajeError", e.getMessage());
        }
        return "redirect:/asistencia/reloj";
    }

    // Pantalla administrativa para ver el reporte
    @GetMapping("/reporte")
    public String reporteAsistencias(Model model) {
        model.addAttribute("asistencias", asistenciaService.listarTodas());
        model.addAttribute("titulo", "Reporte de Asistencia");
        return "asistencia/reporte";
    }
}
