package com.tuapp.restaurante.controllers;

import com.tuapp.restaurante.models.Usuario;
import com.tuapp.restaurante.services.UsuarioService;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/usuarios")
public class UsuarioController {


    public UsuarioController(UsuarioService usuarioService) {
        this.usuarioService = usuarioService;
    }

    private final UsuarioService usuarioService;

    /** GET /usuarios → Lista todos los usuarios. */
    @GetMapping
    public String listar(Model model) {
        model.addAttribute("usuarios", usuarioService.listarTodos());
        model.addAttribute("titulo", "Gestión de Usuarios");
        return "usuarios/lista";
    }

    /** GET /usuarios/nuevo → Formulario de creación. */
    @GetMapping("/nuevo")
    public String mostrarFormularioNuevo(Model model) {
        model.addAttribute("usuario", new Usuario());
        model.addAttribute("titulo", "Nuevo Usuario");
        model.addAttribute("esNuevo", true);
        return "usuarios/formulario";
    }

    /** POST /usuarios/guardar → Crea un nuevo usuario (encripta contraseña). */
    @PostMapping("/guardar")
    public String guardar(@Valid @ModelAttribute("usuario") Usuario usuario,
            BindingResult resultado,
            RedirectAttributes flash,
            Model model) {

        if (resultado.hasErrors()) {
            model.addAttribute("titulo", "Nuevo Usuario");
            model.addAttribute("esNuevo", true);
            return "usuarios/formulario";
        }

        try {
            usuarioService.registrarUsuario(usuario);
            flash.addFlashAttribute("mensajeExito", "Usuario creado exitosamente.");
        } catch (Exception e) {
            flash.addFlashAttribute("mensajeError", "Error: " + e.getMessage());
        }

        return "redirect:/usuarios";
    }

    /** GET /usuarios/editar/{id} → Formulario de edición pre-llenado. */
    @GetMapping("/editar/{id}")
    public String mostrarFormularioEditar(@PathVariable Long id,
            Model model,
            RedirectAttributes flash) {
        return usuarioService.buscarPorId(id)
                .map(usuario -> {
                    // Limpiamos la contraseña para no mostrarla en el form
                    usuario.setPassword("");
                    model.addAttribute("usuario", usuario);
                    model.addAttribute("titulo", "Editar Usuario");
                    model.addAttribute("esNuevo", false);
                    return "usuarios/formulario";
                })
                .orElseGet(() -> {
                    flash.addFlashAttribute("mensajeError", "Usuario no encontrado con ID: " + id);
                    return "redirect:/usuarios";
                });
    }

    /** POST /usuarios/actualizar → Guarda los cambios del usuario editado. */
    @PostMapping("/actualizar")
    public String actualizar(@ModelAttribute("usuario") Usuario usuario,
            @RequestParam(value = "nuevaPassword", required = false) String nuevaPassword,
            RedirectAttributes flash,
            Model model) {
        try {
            usuarioService.actualizar(usuario, nuevaPassword);
            flash.addFlashAttribute("mensajeExito", "Usuario actualizado exitosamente.");
        } catch (Exception e) {
            flash.addFlashAttribute("mensajeError", "Error: " + e.getMessage());
        }
        return "redirect:/usuarios";
    }

    /** POST /usuarios/eliminar/{id} → Elimina un usuario. */
    @PostMapping("/eliminar/{id}")
    public String eliminar(@PathVariable Long id, RedirectAttributes flash) {
        try {
            usuarioService.eliminar(id);
            flash.addFlashAttribute("mensajeExito", "Usuario eliminado exitosamente.");
        } catch (Exception e) {
            flash.addFlashAttribute("mensajeError", "Error al eliminar: " + e.getMessage());
        }
        return "redirect:/usuarios";
    }
}
