package com.tuapp.restaurante.services;

import com.tuapp.restaurante.models.Asistencia;
import com.tuapp.restaurante.models.Usuario;
import com.tuapp.restaurante.repositories.AsistenciaRepository;
import com.tuapp.restaurante.repositories.UsuarioRepository;
import org.springframework.stereotype.Service;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.List;

@Service
public class AsistenciaService {

    private final AsistenciaRepository asistenciaRepository;
    private final UsuarioRepository usuarioRepository;

    public AsistenciaService(AsistenciaRepository asistenciaRepository, UsuarioRepository usuarioRepository) {
        this.asistenciaRepository = asistenciaRepository;
        this.usuarioRepository = usuarioRepository;
    }

    public List<Asistencia> listarTodas() {
        return asistenciaRepository.findByOrderByHoraEntradaDesc();
    }

    public String registrarAsistenciaPorPin(String pin) {
        if (pin == null || pin.isEmpty()) {
            throw new RuntimeException("PIN inválido");
        }

        Optional<Usuario> userOpt = usuarioRepository.findByActivoTrue().stream()
                .filter(u -> pin.equals(u.getPin()))
                .findFirst();

        if (userOpt.isEmpty()) {
            throw new RuntimeException("PIN incorrecto o usuario inactivo");
        }

        Usuario usuario = userOpt.get();

        // Buscar si ya tiene una entrada sin salida
        Optional<Asistencia> asistenciaAbierta = asistenciaRepository.findTopByUsuarioAndHoraSalidaIsNullOrderByHoraEntradaDesc(usuario);

        if (asistenciaAbierta.isPresent()) {
            // Marcar salida
            Asistencia a = asistenciaAbierta.get();
            a.marcarSalida(LocalDateTime.now());
            asistenciaRepository.save(a);
            return "¡Adiós " + usuario.getNombreCompleto() + "! Salida registrada a las " + a.getHoraSalida().toLocalTime();
        } else {
            // Marcar entrada
            Asistencia nueva = new Asistencia(usuario, LocalDateTime.now());
            asistenciaRepository.save(nueva);
            return "¡Hola " + usuario.getNombreCompleto() + "! Entrada registrada a las " + nueva.getHoraEntrada().toLocalTime();
        }
    }
}
