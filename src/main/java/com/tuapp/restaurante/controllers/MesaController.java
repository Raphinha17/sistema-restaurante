package com.tuapp.restaurante.controllers;

import com.tuapp.restaurante.models.Mesa;
import com.tuapp.restaurante.repositories.MesaRepository;
import com.tuapp.restaurante.services.AuditoriaService;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDateTime;
import java.util.List;

@Controller
@RequestMapping("/mesas")
public class MesaController {


    public MesaController(MesaRepository mesaRepository, AuditoriaService auditoriaService) {
        this.mesaRepository = mesaRepository;
        this.auditoriaService = auditoriaService;
    }

    private final MesaRepository mesaRepository;
    private final AuditoriaService auditoriaService;

    // ─── MAPA VISUAL ─────────────────────────────────────────────────────────────
    @GetMapping
    public String mapa(Model model) {
        List<Mesa> todas = mesaRepository.findByActivoTrueOrderByNumeroAsc();
        long libres   = todas.stream().filter(m -> "LIBRE".equals(m.getEstado())).count();
        long ocupadas = todas.stream().filter(m -> "OCUPADA".equals(m.getEstado())).count();
        long sucias   = todas.stream().filter(m -> "SUCIA".equals(m.getEstado())).count();
        long reservadas = todas.stream().filter(m -> "RESERVADA".equals(m.getEstado())).count();

        model.addAttribute("mesas", todas);
        model.addAttribute("totalMesas", todas.size());
        model.addAttribute("libres", libres);
        model.addAttribute("ocupadas", ocupadas);
        model.addAttribute("sucias", sucias);
        model.addAttribute("reservadas", reservadas);
        return "mesas/mapa";
    }

    // ─── FORMULARIO NUEVA MESA ───────────────────────────────────────────────────
    @GetMapping("/nueva")
    public String formularioNueva(Model model) {
        model.addAttribute("mesa", new Mesa());
        model.addAttribute("titulo", "Nueva Mesa");
        return "mesas/formulario";
    }

    // ─── FORMULARIO EDITAR ───────────────────────────────────────────────────────
    @GetMapping("/editar/{id}")
    public String formularioEditar(@PathVariable Long id, Model model) {
        Mesa mesa = mesaRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Mesa no encontrada"));
        model.addAttribute("mesa", mesa);
        model.addAttribute("titulo", "Editar Mesa #" + mesa.getNumero());
        return "mesas/formulario";
    }

    // ─── GUARDAR ────────────────────────────────────────────────────────────────
    @PostMapping("/guardar")
    public String guardar(@ModelAttribute Mesa mesa, RedirectAttributes flash) {
        try {
            if (mesa.getEstado() == null || mesa.getEstado().isBlank()) {
                mesa.setEstado("LIBRE");
            }
            mesaRepository.save(mesa);
            flash.addFlashAttribute("mensajeExito", "Mesa #" + mesa.getNumero() + " guardada correctamente.");
        } catch (Exception e) {
            flash.addFlashAttribute("mensajeError", "Error al guardar: " + e.getMessage());
        }
        return "redirect:/mesas";
    }

    // ─── CAMBIAR ESTADO ──────────────────────────────────────────────────────────
    @PostMapping("/{id}/estado")
    public String cambiarEstado(@PathVariable Long id,
                                @RequestParam("estado") String estado,
                                Authentication auth,
                                RedirectAttributes flash) {
        mesaRepository.findById(id).ifPresent(mesa -> {
            String estadoAnterior = mesa.getEstado();
            mesa.setEstado(estado);

            if ("OCUPADA".equals(estado)) {
                mesa.setHoraApertura(LocalDateTime.now());
                mesa.setMozo(auth != null ? auth.getName() : "Sistema");
            } else if ("LIBRE".equals(estado)) {
                mesa.setHoraApertura(null);
                mesa.setMozo(null);
                mesa.setVentaActual(null);
            }

            mesaRepository.save(mesa);
            auditoriaService.registrarLog("MESAS", "CAMBIO_ESTADO_MESA",
                    "Mesa #" + mesa.getNumero() + " cambió de " + estadoAnterior + " a " + estado +
                    (auth != null ? ". Usuario: " + auth.getName() : ""));
        });
        flash.addFlashAttribute("mensajeExito", "Estado de mesa actualizado.");
        return "redirect:/mesas";
    }

    // ─── ELIMINAR ────────────────────────────────────────────────────────────────
    @PostMapping("/eliminar/{id}")
    public String eliminar(@PathVariable Long id, RedirectAttributes flash) {
        mesaRepository.findById(id).ifPresent(mesa -> {
            if ("OCUPADA".equals(mesa.getEstado())) {
                flash.addFlashAttribute("mensajeError", "No se puede eliminar una mesa ocupada.");
                return;
            }
            mesa.setActivo(false);
            mesaRepository.save(mesa);
            flash.addFlashAttribute("mensajeExito", "Mesa eliminada correctamente.");
        });
        return "redirect:/mesas";
    }
}
