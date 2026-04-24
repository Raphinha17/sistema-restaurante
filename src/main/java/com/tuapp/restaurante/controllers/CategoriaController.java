package com.tuapp.restaurante.controllers;

import com.tuapp.restaurante.models.Categoria;
import com.tuapp.restaurante.services.CategoriaService;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Controlador MVC para el CRUD de Categorías.
 *
 * @Controller        → Clase que maneja peticiones HTTP y retorna vistas.
 * @RequestMapping    → Prefijo de ruta para todos los métodos del controlador.
 * @RequiredArgsConstructor → Inyección por constructor (Lombok).
 */
@Controller
@RequestMapping("/categorias")
public class CategoriaController {


    public CategoriaController(CategoriaService categoriaService) {
        this.categoriaService = categoriaService;
    }

    private final CategoriaService categoriaService;

    /**
     * GET /categorias → Lista todas las categorías.
     * Model → Objeto que pasa datos desde el controlador a la vista Thymeleaf.
     */
    @GetMapping
    public String listar(Model model) {
        model.addAttribute("categorias", categoriaService.listarTodas());
        model.addAttribute("titulo", "Gestión de Categorías");
        model.addAttribute("nuevaCategoria", new Categoria());
        return "categorias/lista";
    }

    /**
     * GET /categorias/nuevo → Muestra el formulario para crear una nueva categoría.
     */
    @GetMapping("/nuevo")
    public String mostrarFormularioNuevo(Model model) {
        model.addAttribute("categorias", categoriaService.listarTodas());
        model.addAttribute("nuevaCategoria", new Categoria());
        model.addAttribute("titulo", "Gestión de Categorías");
        return "categorias/lista";
    }

    /**
     * POST /categorias/guardar → Procesa el formulario de creación/edición.
     */
    @PostMapping("/guardar")
    public String guardar(@Valid @ModelAttribute("nuevaCategoria") Categoria categoria,
                          BindingResult resultado,
                          RedirectAttributes atributosRedireccion,
                          Model model) {

        if (resultado.hasErrors()) {
            model.addAttribute("categorias", categoriaService.listarTodas());
            model.addAttribute("titulo", "Gestión de Categorías");
            model.addAttribute("mensajeError", "Error al validar la categoría.");
            return "categorias/lista";
        }

        try {
            categoriaService.guardar(categoria);
            atributosRedireccion.addFlashAttribute("mensajeExito",
                    "Categoría guardada exitosamente.");
        } catch (Exception e) {
            atributosRedireccion.addFlashAttribute("mensajeError",
                    "Error al guardar la categoría: " + e.getMessage());
        }

        return "redirect:/categorias";
    }

    /**
     * GET /categorias/editar/{id} → Muestra el formulario pre-llenado para editar.
     */
    @GetMapping("/editar/{id}")
    public String mostrarFormularioEditar(@PathVariable Long id,
                                          Model model,
                                          RedirectAttributes atributosRedireccion) {
        return categoriaService.buscarPorId(id)
                .map(categoria -> {
                    model.addAttribute("categorias", categoriaService.listarTodas());
                    model.addAttribute("nuevaCategoria", categoria);
                    model.addAttribute("titulo", "Gestión de Categorías");
                    return "categorias/lista";
                })
                .orElseGet(() -> {
                    atributosRedireccion.addFlashAttribute("mensajeError",
                            "Categoría no encontrada con ID: " + id);
                    return "redirect:/categorias";
                });
    }

    /**
     * POST /categorias/eliminar/{id} → Elimina una categoría por ID.
     * Usamos POST (form) para que Spring Security incluya el token CSRF automáticamente.
     */
    @PostMapping("/eliminar/{id}")
    public String eliminar(@PathVariable Long id,
                           RedirectAttributes atributosRedireccion) {
        try {
            categoriaService.eliminar(id);
            atributosRedireccion.addFlashAttribute("mensajeExito",
                    "Categoría eliminada exitosamente.");
        } catch (Exception e) {
            atributosRedireccion.addFlashAttribute("mensajeError",
                    "Error al eliminar la categoría: " + e.getMessage());
        }
        return "redirect:/categorias";
    }
}
