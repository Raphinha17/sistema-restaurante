package com.tuapp.restaurante.controllers;

import com.tuapp.restaurante.services.ProductoService;
import com.tuapp.restaurante.services.UsuarioService;
import com.tuapp.restaurante.services.VentaService;
import com.tuapp.restaurante.models.Usuario;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/pos")
@RequiredArgsConstructor
public class VentaController {

    private final VentaService ventaService;
    private final ProductoService productoService;
    private final UsuarioService usuarioService;

    @GetMapping
    public String terminalPuntoVenta(Model model) {
        model.addAttribute("productos", productoService.listarTodos());
        return "pos/index";
    }

    @PostMapping("/vender")
    public String procesarVenta(@RequestParam("productoId") Long productoId,
            @RequestParam(value = "cantidadVendida", defaultValue = "1") Integer cantidadVendida,
            Authentication auth,
            RedirectAttributes flash) {
        try {
            Usuario usuarioAuth = usuarioService.buscarPorUsername(auth.getName()).orElseThrow();
            ventaService.procesarVenta(productoId, cantidadVendida, usuarioAuth.getId());
            flash.addFlashAttribute("mensajeExito", "¡Venta completada con éxito!");
        } catch (RuntimeException re) {
            flash.addFlashAttribute("mensajeError", "Cuidado: " + re.getMessage());
        } catch (Exception e) {
            flash.addFlashAttribute("mensajeError", "Error inesperado: " + e.getMessage());
        }
        return "redirect:/pos";
    }
}
