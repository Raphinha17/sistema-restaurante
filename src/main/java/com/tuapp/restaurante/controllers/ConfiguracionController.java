package com.tuapp.restaurante.controllers;

import com.tuapp.restaurante.models.ConfiguracionSistema;
import com.tuapp.restaurante.services.ConfiguracionService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/configuracion")
public class ConfiguracionController {

    private final ConfiguracionService configuracionService;

    public ConfiguracionController(ConfiguracionService configuracionService) {
        this.configuracionService = configuracionService;
    }

    @GetMapping
    public String index(Model model) {
        ConfiguracionSistema config = configuracionService.obtener();
        model.addAttribute("configuracion", config);
        model.addAttribute("titulo", "Configuración del Sistema");
        return "configuracion/index";
    }

    @PostMapping("/guardar")
    public String guardar(@ModelAttribute("configuracion") ConfiguracionSistema configuracion, RedirectAttributes flash, jakarta.servlet.http.HttpServletRequest request) {
        try {
            ConfiguracionSistema existing = configuracionService.obtener();
            
            // Si el usuario NO es superadmin, preservamos los valores del plan
            if (!request.isUserInRole("ROLE_SUPER_ADMIN")) {
                configuracion.setNivelPlan(existing.getNivelPlan());
                configuracion.setModMesas(existing.getModMesas());
                configuracion.setModReservas(existing.getModReservas());
                configuracion.setModKds(existing.getModKds());
                configuracion.setModClientes(existing.getModClientes());
                configuracion.setModCaja(existing.getModCaja());
                configuracion.setModHistorial(existing.getModHistorial());
                configuracion.setModReportes(existing.getModReportes());
                configuracion.setModGastos(existing.getModGastos());
                configuracion.setModAsistencia(existing.getModAsistencia());
                configuracion.setModIa(existing.getModIa());
            }

            configuracionService.guardar(configuracion);
            flash.addFlashAttribute("mensajeExito", "Configuración actualizada correctamente.");
        } catch (Exception e) {
            flash.addFlashAttribute("mensajeError", "Error al guardar la configuración: " + e.getMessage());
        }
        return "redirect:/configuracion";
    }
}
