package com.tuapp.restaurante.services;

import com.tuapp.restaurante.models.ConfiguracionSistema;
import com.tuapp.restaurante.repositories.ConfiguracionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ConfiguracionService {

    private final ConfiguracionRepository configuracionRepository;

    public ConfiguracionService(ConfiguracionRepository configuracionRepository) {
        this.configuracionRepository = configuracionRepository;
    }

    /** Obtiene la configuración del sistema (singleton, id=1). Si no existe, devuelve valores por defecto. */
    @Transactional(readOnly = true)
    public ConfiguracionSistema obtener() {
        return configuracionRepository.findById(1L)
                .orElseGet(ConfiguracionSistema::new);
    }

    /** Guarda o actualiza la configuración. Siempre trabaja con id=1. */
    @Transactional
    public ConfiguracionSistema guardar(ConfiguracionSistema config) {
        config.setId(1L);
        return configuracionRepository.save(config);
    }
}
