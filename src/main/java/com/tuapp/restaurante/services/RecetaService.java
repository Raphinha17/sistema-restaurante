package com.tuapp.restaurante.services;

import com.tuapp.restaurante.models.Receta;
import com.tuapp.restaurante.repositories.RecetaRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class RecetaService {

    private final RecetaRepository recetaRepository;

    @Transactional
    public Receta agregarIngrediente(Receta receta) {
        return recetaRepository.save(receta);
    }

    @Transactional
    public void eliminarIngrediente(Long id) {
        recetaRepository.deleteById(id);
    }
}
