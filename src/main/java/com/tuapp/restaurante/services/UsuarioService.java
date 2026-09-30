package com.tuapp.restaurante.services;

import com.tuapp.restaurante.models.Usuario;
import com.tuapp.restaurante.models.ConfiguracionSistema;
import com.tuapp.restaurante.repositories.UsuarioRepository;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

@Service
public class UsuarioService implements UserDetailsService {


    public UsuarioService(UsuarioRepository usuarioRepository, PasswordEncoder passwordEncoder,
                          ConfiguracionService configuracionService, AttendancePinCodec pinCodec) {
        this.usuarioRepository = usuarioRepository;
        this.passwordEncoder = passwordEncoder;
        this.configuracionService = configuracionService;
        this.pinCodec = pinCodec;
    }

    private final UsuarioRepository usuarioRepository;
    private final PasswordEncoder passwordEncoder;
    private final ConfiguracionService configuracionService;
    private final AttendancePinCodec pinCodec;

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
    public Usuario registrarUsuario(Usuario usuario, String pinNuevo) {
        if (usuarioRepository.existsByUsername(usuario.getUsername())) {
            throw new IllegalArgumentException(
                    "Ya existe un usuario con el username: " + usuario.getUsername());
        }

        // Validar límite de usuarios activos en el plan (solo si se intenta registrar como activo)
        if (usuario.isActivo()) {
            long activos = usuarioRepository.countByActivoTrue();
            ConfiguracionSistema cfg = configuracionService.obtener();
            if (activos >= cfg.getLimiteUsuarios()) {
                throw new IllegalStateException("Límite de usuarios activos alcanzado para tu plan (" + cfg.getLimiteUsuarios() + "). Desactiva un usuario antes de crear uno nuevo.");
            }
        }

        usuario.setPinDigest(null);
        if (pinNuevo != null && !pinNuevo.isBlank()) {
            String digest = pinCodec.pinDigest(pinNuevo);
            if (usuarioRepository.existsByPinDigest(digest)) {
                throw new IllegalArgumentException("El PIN ya está asignado a otro usuario.");
            }
            usuario.setPinDigest(digest);
        }
        usuario.setPassword(passwordEncoder.encode(usuario.getPassword()));
        return saveWithUniquePin(usuario);
    }

    /**
     * Actualiza un usuario existente.
     * Si nuevaPassword viene en blanco, conserva la contrasena actual.
     * Si viene rellena, la re-encripta con BCrypt.
     */
    @Transactional
    public Usuario actualizar(Usuario usuarioEditado, String nuevaPassword,
                              String pinNuevo, boolean revocarPin) {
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
        
        // Validar límite si se está activando a un usuario que estaba inactivo
        if (!existente.isActivo() && usuarioEditado.isActivo()) {
            long activos = usuarioRepository.countByActivoTrue();
            ConfiguracionSistema cfg = configuracionService.obtener();
            if (activos >= cfg.getLimiteUsuarios()) {
                throw new IllegalStateException("No se puede activar el usuario. Has alcanzado el límite de usuarios activos (" + cfg.getLimiteUsuarios() + ").");
            }
        }
        
        existente.setActivo(usuarioEditado.isActivo());
        
        if (revocarPin && pinNuevo != null && !pinNuevo.isBlank()) {
            throw new IllegalArgumentException("No se puede asignar y revocar el PIN en la misma operación.");
        }
        if (revocarPin) {
            existente.setPinDigest(null);
        } else if (pinNuevo != null && !pinNuevo.isBlank()) {
            String digest = pinCodec.pinDigest(pinNuevo);
            if (usuarioRepository.existsByPinDigestAndIdNot(digest, existente.getId())) {
                throw new IllegalArgumentException("El PIN ya está asignado a otro usuario.");
            }
            existente.setPinDigest(digest);
        }

        if (nuevaPassword != null && !nuevaPassword.isBlank()) {
            existente.setPassword(passwordEncoder.encode(nuevaPassword));
        }

        return saveWithUniquePin(existente);
    }

    private Usuario saveWithUniquePin(Usuario usuario) {
        try {
            return usuarioRepository.saveAndFlush(usuario);
        } catch (DataIntegrityViolationException exception) {
            if (exception.getMostSpecificCause().getMessage().contains("usuario_pin_digest_unique")) {
                throw new IllegalArgumentException("El PIN ya está asignado a otro usuario.");
            }
            throw exception;
        }
    }

    /** Lista todos los usuarios. */
    @Transactional(readOnly = true)
    public List<Usuario> listarTodos() {
        return usuarioRepository.findAll();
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
