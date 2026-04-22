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
        // Agrega la lista de categorías al modelo con el nombre "categorias"
        model.addAttribute("categorias", categoriaService.listarTodas());
        model.addAttribute("titulo", "Gestión de Categorías");
        return "categorias/lista";  // templates/categorias/lista.html
    }

    /**
     * GET /categorias/nuevo → Muestra el formulario para crear una nueva categoría.
     */
    @GetMapping("/nuevo")
    public String mostrarFormularioNuevo(Model model) {
        // Pasamos un objeto vacio al formulario para el binding
        model.addAttribute("categoria", new Categoria());
        model.addAttribute("titulo", "Nueva Categoría");
        model.addAttribute("esNuevo", true);
        return "categorias/formulario";  // templates/categorias/formulario.html
    }

    /**
     * POST /categorias/guardar → Procesa el formulario de creación/edición.
     *
     * @Valid           → Activa las validaciones de Bean Validation (@NotBlank, etc.)
     * BindingResult   → Contiene los errores de validación (si los hay)
     * RedirectAttributes → Pasa mensajes flash entre redirecciones
     */
    @PostMapping("/guardar")
    public String guardar(@Valid @ModelAttribute("categoria") Categoria categoria,
                          BindingResult resultado,
                          RedirectAttributes atributosRedireccion,
                          Model model) {

        // Si hay errores de validación, regresamos al formulario con los errores
        if (resultado.hasErrors()) {
            model.addAttribute("titulo", categoria.getId() == null ? "Nueva Categoría" : "Editar Categoría");
            model.addAttribute("esNuevo", categoria.getId() == null);
            return "categorias/formulario";
        }

        try {
            categoriaService.guardar(categoria);
            // addFlashAttribute → El atributo persiste solo en la siguiente petición (POST-Redirect-GET)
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
        // Patrón Optional: evita NullPointerException
        return categoriaService.buscarPorId(id)
                .map(categoria -> {
                    model.addAttribute("categoria", categoria);
                    model.addAttribute("titulo", "Editar Categoría");
                    model.addAttribute("esNuevo", false);
                    return "categorias/formulario";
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
