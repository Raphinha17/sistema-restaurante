package com.tuapp.restaurante.controllers;

import com.tuapp.restaurante.models.MovimientoInventario;
import com.tuapp.restaurante.models.Usuario;
import com.tuapp.restaurante.services.InsumoService;
import com.tuapp.restaurante.services.MovimientoInventarioService;
import com.tuapp.restaurante.services.UsuarioService;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/movimientos")
public class MovimientoInventarioController {


    public MovimientoInventarioController(MovimientoInventarioService movimientoService, InsumoService insumoService, UsuarioService usuarioService) {
        this.movimientoService = movimientoService;
        this.insumoService = insumoService;
        this.usuarioService = usuarioService;
    }

    private final MovimientoInventarioService movimientoService;
    private final InsumoService insumoService;
    private final UsuarioService usuarioService;

    @GetMapping("/insumo/{insumoId}")
    public String listarPorInsumo(@PathVariable Long insumoId, Model model, RedirectAttributes flash) {
        return insumoService.buscarPorId(insumoId).map(insumo -> {
            model.addAttribute("insumo", insumo);
            model.addAttribute("movimientos", movimientoService.listarPorInsumo(insumoId));
            model.addAttribute("titulo", "Historial de Movimientos: " + insumo.getNombre());
            return "movimientos/lista";
        }).orElseGet(() -> {
            flash.addFlashAttribute("mensajeError", "Insumo no encontrado.");
            return "redirect:/insumos";
        });
    }

    @GetMapping("/registrar/{insumoId}")
    public String mostrarFormularioRegistrar(@PathVariable Long insumoId, Model model, RedirectAttributes flash) {
        return insumoService.buscarPorId(insumoId).map(insumo -> {
            MovimientoInventario mov = new MovimientoInventario();
            mov.setInsumo(insumo);
            model.addAttribute("movimiento", mov);
            model.addAttribute("titulo", "Registrar Movimiento para: " + insumo.getNombre());
            return "movimientos/registrar";
        }).orElseGet(() -> {
            flash.addFlashAttribute("mensajeError", "Insumo no encontrado.");
            return "redirect:/insumos";
        });
    }

    @PostMapping("/guardar")
    public String guardar(@Valid @ModelAttribute("movimiento") MovimientoInventario movimiento,
                          BindingResult result,
                          Authentication auth,
                          RedirectAttributes flash,
                          Model model) {
        
        if (result.hasErrors()) {
            model.addAttribute("titulo", "Registrar Movimiento");
            return "movimientos/registrar";
        }

        try {
            // Asignar el usuario actual que hizo el movimiento
            Usuario usuarioActual = usuarioService.buscarPorUsername(auth.getName())
                    .orElseThrow(() -> new RuntimeException("Usuario autenticado no existe en BD"));
            
            movimiento.setUsuario(usuarioActual);
            
            // Si es SALIDA o AJUSTE se podría recibir el número en positivo y aquí determinar
            // O directamente confiar en que "ENTRADA" suma y "SALIDA" resta (lógica en el service)
            // Si el user metió negativo en AJUSTE o SALIDA, depende de la vista. Se asume que el user ingresa valores positivos siempre y el tipo manda.
            
            movimientoService.registrarMovimiento(movimiento);
            flash.addFlashAttribute("mensajeExito", "Movimiento registrado y stock actualizado.");
        } catch (Exception e) {
            flash.addFlashAttribute("mensajeError", "Error al registrar: " + e.getMessage());
        }

        return "redirect:/insumos";
    }
}
