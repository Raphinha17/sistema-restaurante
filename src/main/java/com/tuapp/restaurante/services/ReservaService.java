package com.tuapp.restaurante.services;

import com.tuapp.restaurante.models.Mesa;
import com.tuapp.restaurante.models.Reserva;
import com.tuapp.restaurante.repositories.MesaRepository;
import com.tuapp.restaurante.repositories.ReservaRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Service
public class ReservaService {

    @Autowired
    private ReservaRepository reservaRepository;

    @Autowired
    private MesaRepository mesaRepository;

    public List<Reserva> getAllReservas() {
        return reservaRepository.findAll();
    }

    public List<Reserva> getProximasActivas() {
        return reservaRepository.findProximasActivas(LocalDateTime.now().minusHours(1)); // Mostrar desde hace 1 hr por retrasos
    }

    public Optional<Reserva> getReservaById(Long id) {
        return reservaRepository.findById(id);
    }

    public Reserva saveReserva(Reserva reserva) {
        // Validar mesa si viene especificada
        if (reserva.getMesa() != null && reserva.getMesa().getId() != null) {
            Mesa m = mesaRepository.findById(reserva.getMesa().getId()).orElse(null);
            reserva.setMesa(m);
            // Validación básica de conflictos (margen de 2 horas)
            if (m != null && reserva.getId() == null) {
                LocalDateTime desde = reserva.getFechaHora().minusHours(2);
                LocalDateTime hasta = reserva.getFechaHora().plusHours(2);
                List<Reserva> conflictos = reservaRepository.findConflictosMesa(m.getId(), desde, hasta);
                if (!conflictos.isEmpty()) {
                    throw new RuntimeException("La mesa ya tiene una reserva cercana en esta fecha/hora.");
                }
            }
        } else {
            // Evitar TransientPropertyValueException si la mesa está vacía
            reserva.setMesa(null);
        }

        // Validar cliente CRM si viene especificado
        if (reserva.getCliente() != null && reserva.getCliente().getId() != null) {
            // No es necesario cargar el objeto completo si solo queremos vincularlo,
            // pero validamos que el ID no esté vacío
        } else {
            // Evitar que Hibernate intente guardar un objeto Cliente vacío sin ID
            reserva.setCliente(null);
        }
        return reservaRepository.save(reserva);
    }

    public void deleteReserva(Long id) {
        reservaRepository.deleteById(id);
    }

    public Reserva cambiarEstado(Long id, String nuevoEstado) {
        Reserva reserva = reservaRepository.findById(id)
            .orElseThrow(() -> new RuntimeException("Reserva no encontrada"));
        reserva.setEstado(nuevoEstado);
        
        // Efectos secundarios del estado
        if ("EN_CURSO".equals(nuevoEstado) && reserva.getMesa() != null) {
            Mesa m = reserva.getMesa();
            m.setEstado("OCUPADA");
            mesaRepository.save(m);
        } else if (("COMPLETADA".equals(nuevoEstado) || "CANCELADA".equals(nuevoEstado) || "NO_SHOW".equals(nuevoEstado)) 
                   && reserva.getMesa() != null) {
             // Opcional liberar mesa, depende si tienen venta activa
        }

        return reservaRepository.save(reserva);
    }
}
