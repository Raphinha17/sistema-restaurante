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
import java.util.Set;

@Controller
@RequestMapping("/mesas")
public class MesaController {


    private final MesaRepository mesaRepository;
    private final AuditoriaService auditoriaService;
    private final com.tuapp.restaurante.repositories.ReservaRepository reservaRepository;

    public MesaController(MesaRepository mesaRepository, AuditoriaService auditoriaService, com.tuapp.restaurante.repositories.ReservaRepository reservaRepository) {
        this.mesaRepository = mesaRepository;
        this.auditoriaService = auditoriaService;
        this.reservaRepository = reservaRepository;
    }

    // ─── MAPA VISUAL ─────────────────────────────────────────────────────────────
    @GetMapping
    public String mapa(Model model) {
        List<Mesa> todas = mesaRepository.findByActivoTrueOrderByNumeroAsc();
        long libres   = todas.stream().filter(m -> "LIBRE".equals(m.getEstado())).count();
        long ocupadas = todas.stream().filter(m -> "OCUPADA".equals(m.getEstado())).count();
        long sucias   = todas.stream().filter(m -> "SUCIA".equals(m.getEstado())).count();
        long reservadas = todas.stream().filter(m -> "RESERVADA".equals(m.getEstado())).count();

        // Buscar próximas reservas en las siguientes 3 horas
        LocalDateTime ahora = LocalDateTime.now();
        LocalDateTime enDosHoras = ahora.plusHours(2);
        List<com.tuapp.restaurante.models.Reserva> proximas = reservaRepository.findProximasActivas(ahora);
        
        java.util.Map<Long, com.tuapp.restaurante.models.Reserva> proximasReservas = new java.util.HashMap<>();
        for (com.tuapp.restaurante.models.Reserva r : proximas) {
            if (r.getMesa() != null && r.getFechaHora().isBefore(enDosHoras)) {
                // Como están ordenadas por fecha, la primera que encontremos es la más próxima
                if (!proximasReservas.containsKey(r.getMesa().getId())) {
                    proximasReservas.put(r.getMesa().getId(), r);
                }
            }
        }

        model.addAttribute("mesas", todas);
        model.addAttribute("totalMesas", todas.size());
        model.addAttribute("libres", libres);
        model.addAttribute("ocupadas", ocupadas);
        model.addAttribute("sucias", sucias);
        model.addAttribute("reservadas", reservadas);
        model.addAttribute("proximasReservas", proximasReservas);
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
            
            // Verificar si ya existe una mesa con ese número
            Mesa existente = mesaRepository.findByNumero(mesa.getNumero()).orElse(null);
            
            if (mesa.getId() == null) {
                // CASO NUEVA MESA
                if (existente != null) {
                    if (!existente.isActivo()) {
                        // Reactivar mesa existente
                        existente.setActivo(true);
                        existente.setCapacidad(mesa.getCapacidad());
                        existente.setZona(mesa.getZona());
                        existente.setEstado(mesa.getEstado());
                        mesaRepository.save(existente);
                        flash.addFlashAttribute("mensajeExito", "Mesa #" + mesa.getNumero() + " reactivada correctamente.");
                        return "redirect:/mesas";
                    } else {
                        flash.addFlashAttribute("mensajeError", "Ya existe una mesa activa con el número " + mesa.getNumero());
                        return "redirect:/mesas";
                    }
                }
            } else {
                // CASO EDICIÓN
                if (existente != null && !existente.getId().equals(mesa.getId())) {
                    flash.addFlashAttribute("mensajeError", "No puedes usar el número " + mesa.getNumero() + " porque ya pertenece a otra mesa.");
                    return "redirect:/mesas";
                }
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
                                @RequestParam(value = "decisionLiberacion", required = false) String decisionLiberacion,
                                Authentication auth,
                                RedirectAttributes flash) {
        Mesa actual = mesaRepository.findById(id).orElse(null);
        if (actual == null) {
            flash.addFlashAttribute("mensajeError", "No se encontró la mesa solicitada.");
            return "redirect:/mesas";
        }
        String estadoActual = actual.getEstado();
        if (!estadosConocidos().contains(estado) || !transicionPermitida(estadoActual, estado)) {
            flash.addFlashAttribute("mensajeError", "Transición de mesa no permitida: " + estadoActual + " → " + estado + ".");
            return "redirect:/mesas";
        }
        boolean seLibera = ("OCUPADA".equals(estadoActual) && "SUCIA".equals(estado))
                || ("SUCIA".equals(estadoActual) && "LIBRE".equals(estado));
        if (seLibera && (decisionLiberacion == null
                || !Set.of("SIN_CARRITO", "DESCARTAR").contains(decisionLiberacion))) {
            // Es una declaración del cliente: el servidor no puede inspeccionar sessionStorage.
            flash.addFlashAttribute("mensajeError", "Confirma qué hacer con el carrito antes de liberar la mesa.");
            return "redirect:/mesas";
        }
        String estadoAnterior = actual.getEstado();
        actual.setEstado(estado);

        if ("OCUPADA".equals(estado)) {
            actual.setHoraApertura(LocalDateTime.now());
            actual.setMozo(auth != null ? auth.getName() : "Sistema");
        } else if ("LIBRE".equals(estado)) {
            actual.setHoraApertura(null);
            actual.setMozo(null);
            actual.setVentaActual(null);
        }

        mesaRepository.save(actual);
        auditoriaService.registrarLog("MESAS", "CAMBIO_ESTADO_MESA",
                "Mesa #" + actual.getNumero() + " cambió de " + estadoAnterior + " a " + estado +
                (auth != null ? ". Usuario: " + auth.getName() : ""));
        if (seLibera && "DESCARTAR".equals(decisionLiberacion)) {
            flash.addFlashAttribute("carritoDescartadoMesaId", id);
        }
        flash.addFlashAttribute("mensajeExito", "Estado de mesa actualizado.");
        return "redirect:/mesas";
    }

    private Set<String> estadosConocidos() {
        return Set.of("LIBRE", "OCUPADA", "SUCIA", "RESERVADA");
    }

    private boolean transicionPermitida(String origen, String destino) {
        if (origen == null) return false;
        return switch (origen) {
            case "LIBRE" -> "OCUPADA".equals(destino);
            case "OCUPADA" -> "SUCIA".equals(destino);
            case "SUCIA" -> "LIBRE".equals(destino);
            case "RESERVADA" -> Set.of("OCUPADA", "LIBRE").contains(destino);
            default -> false;
        };
    }

    // ─── ELIMINAR ────────────────────────────────────────────────────────────────
    @PostMapping("/eliminar/{id}")
    public String eliminar(@PathVariable Long id, RedirectAttributes flash) {
        mesaRepository.findById(id).ifPresent(mesa -> {
            if ("OCUPADA".equals(mesa.getEstado())) {
                flash.addFlashAttribute("mensajeError", "No se puede eliminar una mesa ocupada.");
                return;
            }
            
            // Desvincular reservas asociadas a esta mesa antes de eliminarla
            reservaRepository.desvincularMesa(mesa.getId());
            
            // Cambiamos a eliminación REAL para evitar conflictos de número único
            mesaRepository.delete(mesa);
            flash.addFlashAttribute("mensajeExito", "Mesa eliminada permanentemente.");
        });
        return "redirect:/mesas";
    }
}
