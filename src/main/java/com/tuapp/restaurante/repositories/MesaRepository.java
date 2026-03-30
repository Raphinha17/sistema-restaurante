package com.tuapp.restaurante.repositories;

import com.tuapp.restaurante.models.Mesa;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.Optional;

@Repository
public interface MesaRepository extends JpaRepository<Mesa, Long> {
    List<Mesa> findAllByOrderByNumeroAsc();
    List<Mesa> findByEstado(String estado);
    Optional<Mesa> findByNumero(Integer numero);
    List<Mesa> findByActivoTrueOrderByNumeroAsc();
}
