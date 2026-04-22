package com.tuapp.restaurante.services;

import com.tuapp.restaurante.models.Usuario;
import com.tuapp.restaurante.repositories.UsuarioRepository;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

@Service
public class UsuarioService implements UserDetailsService {


    public UsuarioService(UsuarioRepository usuarioRepository, PasswordEncoder passwordEncoder) {
        this.usuarioRepository = usuarioRepository;
        this.passwordEncoder = passwordEncoder;
    }

    private final UsuarioRepository usuarioRepository;
    private final PasswordEncoder passwordEncoder;

    /** Carga el usuario por username para Spring Security (login). */
    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        Usuario usuario = usuarioRepository.findByUsername(username)
                .filter(Usuario::isActivo)
                .orElseThrow(() -> new UsernameNotFoundException(
                        "Usuario no encontrado o inactivo: " + username));

        // hasRole("MESERO") en Spring Security busca "ROLE_MESERO".
        // Si el rol en BD ya tiene "ROLE_" no se duplica; si no, se agrega.
        String rolConPrefijo = usuario.getRol().startsWith("ROLE_")
                ? usuario.getRol()
                : "ROLE_" + usuario.getRol();
        SimpleGrantedAuthority autoridad = new SimpleGrantedAuthority(rolConPrefijo);

        return new User(
                usuario.getUsername(),
                usuario.getPassword(),
                Collections.singletonList(autoridad));
    }

    /** Registra un nuevo usuario encriptando su contrasena. */
    @Transactional
    public Usuario registrarUsuario(Usuario usuario) {
        if (usuarioRepository.existsByUsername(usuario.getUsername())) {
            throw new IllegalArgumentException(
                    "Ya existe un usuario con el username: " + usuario.getUsername());
        }
        usuario.setPassword(passwordEncoder.encode(usuario.getPassword()));
        return usuarioRepository.save(usuario);
    }

    /**
     * Actualiza un usuario existente.
     * Si nuevaPassword viene en blanco, conserva la contrasena actual.
     * Si viene rellena, la re-encripta con BCrypt.
     */
    @Transactional
    public Usuario actualizar(Usuario usuarioEditado, String nuevaPassword) {
        Usuario existente = usuarioRepository.findById(usuarioEditado.getId())
                .orElseThrow(() -> new IllegalArgumentException(
                        "Usuario no encontrado con ID: " + usuarioEditado.getId()));

        Optional<Usuario> duplicado = usuarioRepository.findByUsername(usuarioEditado.getUsername());
        if (duplicado.isPresent() && !duplicado.get().getId().equals(usuarioEditado.getId())) {
            throw new IllegalArgumentException(
                    "Ya existe un usuario con el username: " + usuarioEditado.getUsername());
        }

        existente.setUsername(usuarioEditado.getUsername());
        existente.setNombreCompleto(usuarioEditado.getNombreCompleto());
        existente.setRol(usuarioEditado.getRol());

        if (nuevaPassword != null && !nuevaPassword.isBlank()) {
            existente.setPassword(passwordEncoder.encode(nuevaPassword));
        }

        return usuarioRepository.save(existente);
    }

    /** Lista todos los usuarios. */
    @Transactional(readOnly = true)
    public List<Usuario> listarTodos() {
        return usuarioRepository.findByActivoTrue();
    }

    /** Busca un usuario por ID. */
    @Transactional(readOnly = true)
    public Optional<Usuario> buscarPorId(Long id) {
        return usuarioRepository.findById(id);
    }

    /** Busca un usuario por username. */
    @Transactional(readOnly = true)
    public Optional<Usuario> buscarPorUsername(String username) {
        return usuarioRepository.findByUsername(username);
    }

    /** Elimina un usuario por ID. */
    @Transactional
    public void eliminar(Long id) {
        usuarioRepository.findById(id).ifPresent(u -> {
            u.setActivo(false);
            usuarioRepository.save(u);
        });
    }
}
