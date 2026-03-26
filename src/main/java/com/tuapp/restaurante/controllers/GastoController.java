package com.tuapp.restaurante.controllers;

import com.tuapp.restaurante.models.Gasto;
import com.tuapp.restaurante.models.Usuario;
import com.tuapp.restaurante.repositories.GastoRepository;
import com.tuapp.restaurante.services.UsuarioService;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDateTime;

@Controller
@RequestMapping("/gastos")
public class GastoController {


    public GastoController(GastoRepository gastoRepository, UsuarioService usuarioService) {
        this.gastoRepository = gastoRepository;
        this.usuarioService = usuarioService;
    }

    private final GastoRepository gastoRepository;
    private final UsuarioService usuarioService;

    @GetMapping
    public String listar(Model model) {
        model.addAttribute("gastos", gastoRepository.findByOrderByFechaDesc());
        return "gastos/lista";
    }

    @GetMapping("/nuevo")
    public String formulario(Model model) {
        Gasto gasto = new Gasto();
        gasto.setFecha(LocalDateTime.now());
        model.addAttribute("gasto", gasto);
        model.addAttribute("titulo", "Nuevo Gasto");
        return "gastos/formulario";
    }

    @PostMapping("/guardar")
    public String guardar(@ModelAttribute Gasto gasto, Authentication auth, RedirectAttributes flash) {
        try {
            Usuario usuario = usuarioService.buscarPorUsername(auth.getName()).orElseThrow();
            gasto.setUsuario(usuario);
            if (gasto.getFecha() == null) gasto.setFecha(LocalDateTime.now());
            
            gastoRepository.save(gasto);
            flash.addFlashAttribute("mensajeExito", "¡Gasto registrado con éxito!");
        } catch (Exception e) {
            flash.addFlashAttribute("mensajeError", "Error al registrar gasto: " + e.getMessage());
        }
        return "redirect:/gastos";
    }

    @GetMapping("/eliminar/{id}")
    public String eliminar(@PathVariable Long id, RedirectAttributes flash) {
        try {
            gastoRepository.deleteById(id);
            flash.addFlashAttribute("mensajeExito", "Gasto eliminado.");
        } catch (Exception e) {
            flash.addFlashAttribute("mensajeError", "No se pudo eliminar: " + e.getMessage());
        }
        return "redirect:/gastos";
    }
}
