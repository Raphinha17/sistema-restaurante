package com.tuapp.restaurante.controllers;

import com.tuapp.restaurante.models.Producto;
import com.tuapp.restaurante.services.AuditoriaService;
import com.tuapp.restaurante.services.CategoriaService;
import com.tuapp.restaurante.services.ProductoService;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/productos")
public class ProductoController {


    public ProductoController(ProductoService productoService, CategoriaService categoriaService, AuditoriaService auditoriaService) {
        this.productoService = productoService;
        this.categoriaService = categoriaService;
        this.auditoriaService = auditoriaService;
    }

    private final ProductoService productoService;
    private final CategoriaService categoriaService;
    private final AuditoriaService auditoriaService;

    @GetMapping
    public String listar(Model model) {
        model.addAttribute("productos", productoService.listarTodos());
        model.addAttribute("titulo", "Menú / Productos");
        return "productos/lista";
    }

    @GetMapping("/nuevo")
    public String mostrarFormularioNuevo(Model model) {
        model.addAttribute("producto", new Producto());
        model.addAttribute("categorias", categoriaService.listarTodas());
        model.addAttribute("titulo", "Nuevo Platillo");
        model.addAttribute("esNuevo", true);
        return "productos/formulario";
    }

    @PostMapping("/guardar")
    public String guardar(@Valid @ModelAttribute("producto") Producto producto,
                          BindingResult result,
                          RedirectAttributes flash,
                          Model model) {

        if (result.hasErrors()) {
            model.addAttribute("categorias", categoriaService.listarTodas());
            model.addAttribute("titulo", producto.getId() == null ? "Nuevo Platillo" : "Editar Platillo");
            model.addAttribute("esNuevo", producto.getId() == null);
            return "productos/formulario";
        }

        try {
            productoService.guardar(producto);
            flash.addFlashAttribute("mensajeExito", "Producto guardado exitosamente.");
        } catch (Exception e) {
            flash.addFlashAttribute("mensajeError", "Error: " + e.getMessage());
        }

        return "redirect:/productos";
    }

    @GetMapping("/editar/{id}")
    public String mostrarFormularioEditar(@PathVariable Long id, Model model, RedirectAttributes flash) {
        return productoService.buscarPorId(id).map(producto -> {
            model.addAttribute("producto", producto);
            model.addAttribute("categorias", categoriaService.listarTodas());
            model.addAttribute("titulo", "Editar Platillo");
            model.addAttribute("esNuevo", false);
            return "productos/formulario";
        }).orElseGet(() -> {
            flash.addFlashAttribute("mensajeError", "Producto no encontrado.");
            return "redirect:/productos";
        });
    }

    @PostMapping("/eliminar/{id}")
    public String eliminar(@PathVariable Long id, RedirectAttributes flash) {
        try {
            productoService.eliminar(id);
            auditoriaService.registrarLog("MENU", "ELIMINAR_PRODUCTO", "Se eliminó el producto ID: " + id);
            flash.addFlashAttribute("mensajeExito", "Producto eliminado exitosamente.");
        } catch (Exception e) {
            flash.addFlashAttribute("mensajeError", "Error al eliminar: " + e.getMessage());
        }
        return "redirect:/productos";
    }
}
