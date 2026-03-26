package com.tuapp.restaurante.controllers;

import com.tuapp.restaurante.services.ProductoService;
import com.tuapp.restaurante.services.UsuarioService;
import com.tuapp.restaurante.services.VentaService;
import com.tuapp.restaurante.services.CategoriaService;
import com.tuapp.restaurante.models.Usuario;
import com.tuapp.restaurante.repositories.VentaRepository;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;

@Controller
@RequestMapping("/pos")
public class VentaController {


    public VentaController(VentaService ventaService, ProductoService productoService, UsuarioService usuarioService, CategoriaService categoriaService, VentaRepository ventaRepository) {
        this.ventaService = ventaService;
        this.productoService = productoService;
        this.usuarioService = usuarioService;
        this.categoriaService = categoriaService;
        this.ventaRepository = ventaRepository;
    }

    private final VentaService ventaService;
    private final ProductoService productoService;
    private final UsuarioService usuarioService;
    private final CategoriaService categoriaService;
    private final VentaRepository ventaRepository;

    @GetMapping
    public String terminalPuntoVenta(Model model) {
        model.addAttribute("productos", productoService.listarTodos());
        model.addAttribute("categorias", categoriaService.listarTodas());
        return "pos/index";
    }

    @GetMapping("/historial")
    public String historialVentas(Model model) {
        model.addAttribute("ventas", ventaRepository.findByOrderByFechaDesc());
        return "pos/historial";
    }

    @PostMapping("/venta-multiple")
    public String procesarVentaMultiple(@RequestParam("productoId") List<Long> productoIds,
            @RequestParam("cantidadVendida") List<Integer> cantidades,
            @RequestParam(value = "notas", required = false) List<String> notas,
            @RequestParam(value = "metodoPago", defaultValue = "EFECTIVO") String metodoPago,
            @RequestParam(value = "montoEfectivo", defaultValue = "0") java.math.BigDecimal montoEfectivo,
            @RequestParam(value = "montoTarjeta", defaultValue = "0") java.math.BigDecimal montoTarjeta,
            Authentication auth,
            RedirectAttributes flash) {
        try {
            Usuario usuarioAuth = usuarioService.buscarPorUsername(auth.getName()).orElseThrow();
            com.tuapp.restaurante.models.Venta v = ventaService.procesarVentasMultiples(
                    productoIds, cantidades, notas, usuarioAuth.getId(),
                    metodoPago, montoEfectivo, montoTarjeta);
            flash.addFlashAttribute("mensajeExito", "¡Ticket procesado con éxito!");
            flash.addFlashAttribute("ultimoTicketId", v.getId());
        } catch (RuntimeException re) {
            flash.addFlashAttribute("mensajeError", "Error al procesar pedido: " + re.getMessage());
        } catch (Exception e) {
            flash.addFlashAttribute("mensajeError", "Error crítico: " + e.getMessage());
        }
        return "redirect:/pos";
    }

    @GetMapping("/ticket/{id}")
    public String verTicket(@PathVariable Long id, Model model) {
        model.addAttribute("venta", ventaRepository.findById(id).orElseThrow());
        return "pos/ticket";
    }

    @GetMapping("/cocina/{id}")
    public String verTicketCocina(@PathVariable Long id, Model model) {
        model.addAttribute("venta", ventaRepository.findById(id).orElseThrow());
        return "pos/cocina";
    }

    @PostMapping("/vender")
    public String procesarVenta(@RequestParam("productoId") Long productoId,
            @RequestParam(value = "cantidadVendida", defaultValue = "1") Integer cantidadVendida,
            @RequestParam(value = "nota", required = false) String nota,
            Authentication auth,
            RedirectAttributes flash) {
        try {
            Usuario usuarioAuth = usuarioService.buscarPorUsername(auth.getName()).orElseThrow();
            com.tuapp.restaurante.models.Venta v = ventaService.procesarVenta(productoId, cantidadVendida, nota, usuarioAuth.getId());
            flash.addFlashAttribute("mensajeExito", "¡Venta completada!");
            flash.addFlashAttribute("ultimoTicketId", v.getId());
        } catch (RuntimeException re) {
            flash.addFlashAttribute("mensajeError", "Cuidado: " + re.getMessage());
        } catch (Exception e) {
            flash.addFlashAttribute("mensajeError", "Error inesperado: " + e.getMessage());
        }
        return "redirect:/pos";
    }
}
