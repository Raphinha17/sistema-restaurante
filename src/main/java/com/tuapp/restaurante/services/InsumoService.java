package com.tuapp.restaurante.services;

import com.tuapp.restaurante.models.Insumo;
import com.tuapp.restaurante.repositories.InsumoRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Service
public class InsumoService {

    private final InsumoRepository insumoRepository;

    public InsumoService(InsumoRepository insumoRepository) {
        this.insumoRepository = insumoRepository;
    }

    @Transactional(readOnly = true)
    public List<Insumo> listarTodos() {
        return insumoRepository.findByActivoTrueOrderByIdAsc();
    }

    @Transactional(readOnly = true)
    public Optional<Insumo> buscarPorId(Long id) {
        return insumoRepository.findById(id);
    }

    @Transactional
    public Insumo guardar(Insumo insumo) {
        return insumoRepository.save(insumo);
    }

    @Transactional
    public void eliminar(Long id) {
        insumoRepository.findById(id).ifPresent(insumo -> {
            insumo.setActivo(false);
            insumoRepository.save(insumo);
        });
    }
}
