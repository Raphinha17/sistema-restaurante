package com.tuapp.restaurante.controllers;

import com.tuapp.restaurante.models.Usuario;
import com.tuapp.restaurante.services.UsuarioService;
import com.tuapp.restaurante.services.ConfiguracionService;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/usuarios")
public class UsuarioController {


    public UsuarioController(UsuarioService usuarioService, ConfiguracionService configuracionService) {
        this.usuarioService = usuarioService;
        this.configuracionService = configuracionService;
    }

    private final UsuarioService usuarioService;
    private final ConfiguracionService configuracionService;

    /** GET /usuarios → Lista todos los usuarios. */
    @GetMapping
    public String listar(Model model) {
        model.addAttribute("usuarios", usuarioService.listarTodos());
        model.addAttribute("config", configuracionService.obtener());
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
            @RequestParam(value = "pinNuevo", required = false) String pinNuevo,
            RedirectAttributes flash,
            Model model,
            jakarta.servlet.http.HttpServletRequest request) {

        if (resultado.hasErrors()) {
            String errores = resultado.getAllErrors().stream()
                    .map(org.springframework.validation.ObjectError::getDefaultMessage)
                    .filter(java.util.Objects::nonNull)
                    .distinct()
                    .collect(java.util.stream.Collectors.joining(" "));
            flash.addFlashAttribute("mensajeError", errores.isBlank()
                    ? "Revisa los datos del usuario e inténtalo de nuevo."
                    : "No se pudo crear el usuario: " + errores);
            return "redirect:/usuarios";
        }

        // Prevención: Solo un SUPER_ADMIN puede crear otro SUPER_ADMIN
        if ("ROLE_SUPER_ADMIN".equals(usuario.getRol()) && !request.isUserInRole("ROLE_SUPER_ADMIN")) {
            flash.addFlashAttribute("mensajeError", "No tienes permisos para crear usuarios con nivel de Super Administrador.");
            return "redirect:/usuarios";
        }

        try {
            usuarioService.registrarUsuario(usuario, pinNuevo);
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
            @RequestParam(value = "pinNuevo", required = false) String pinNuevo,
            @RequestParam(value = "revocarPin", defaultValue = "false") boolean revocarPin,
            RedirectAttributes flash,
            Model model,
            jakarta.servlet.http.HttpServletRequest request) {
        
        try {
            Usuario original = usuarioService.buscarPorId(usuario.getId()).orElse(null);
            if (original != null && "ROLE_SUPER_ADMIN".equals(original.getRol()) && !request.isUserInRole("ROLE_SUPER_ADMIN")) {
                flash.addFlashAttribute("mensajeError", "No tienes permisos para modificar a un Super Administrador.");
                return "redirect:/usuarios";
            }
            
            // También prevenir cambiar el rol de otro usuario a SUPER_ADMIN si el usuario actual no lo es
            if ("ROLE_SUPER_ADMIN".equals(usuario.getRol()) && !request.isUserInRole("ROLE_SUPER_ADMIN")) {
                flash.addFlashAttribute("mensajeError", "No puedes asignar el rol de Super Administrador.");
                return "redirect:/usuarios";
            }

            usuarioService.actualizar(usuario, nuevaPassword, pinNuevo, revocarPin);
            flash.addFlashAttribute("mensajeExito", "Usuario actualizado exitosamente.");
        } catch (Exception e) {
            flash.addFlashAttribute("mensajeError", "Error: " + e.getMessage());
        }
        return "redirect:/usuarios";
    }

    /** POST /usuarios/eliminar/{id} → Elimina un usuario. */
    @PostMapping("/eliminar/{id}")
    public String eliminar(@PathVariable Long id, RedirectAttributes flash, jakarta.servlet.http.HttpServletRequest request) {
        try {
            Usuario u = usuarioService.buscarPorId(id).orElse(null);
            if (u != null && "ROLE_SUPER_ADMIN".equals(u.getRol()) && !request.isUserInRole("ROLE_SUPER_ADMIN")) {
                flash.addFlashAttribute("mensajeError", "No puedes eliminar a un Super Administrador.");
                return "redirect:/usuarios";
            }

            usuarioService.eliminar(id);
            flash.addFlashAttribute("mensajeExito", "Usuario eliminado exitosamente.");
        } catch (Exception e) {
            flash.addFlashAttribute("mensajeError", "Error al eliminar: " + e.getMessage());
        }
        return "redirect:/usuarios";
    }
}
