package com.tuapp.restaurante.services;

import com.tuapp.restaurante.models.Insumo;
import com.tuapp.restaurante.models.MovimientoInventario;
import com.tuapp.restaurante.models.SubReceta;
import com.tuapp.restaurante.models.Usuario;
import com.tuapp.restaurante.repositories.InsumoRepository;
import com.tuapp.restaurante.repositories.MovimientoInventarioRepository;
import com.tuapp.restaurante.repositories.UsuarioRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

@Service
public class ProduccionService {

    private final InsumoRepository insumoRepository;
    private final MovimientoInventarioRepository movimientoInventarioRepository;
    private final AuditoriaService auditoriaService;
    private final UsuarioRepository usuarioRepository;

    public ProduccionService(InsumoRepository insumoRepository, 
                             MovimientoInventarioRepository movimientoInventarioRepository,
                             AuditoriaService auditoriaService,
                             UsuarioRepository usuarioRepository) {
        this.insumoRepository = insumoRepository;
        this.movimientoInventarioRepository = movimientoInventarioRepository;
        this.auditoriaService = auditoriaService;
        this.usuarioRepository = usuarioRepository;
    }

    @Transactional
    public void producirInsumo(Long insumoDestinoId, BigDecimal cantidadAProducir, Long usuarioId) {
        if (cantidadAProducir.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("La cantidad a producir debe ser mayor a cero.");
        }

        Insumo destino = insumoRepository.findById(insumoDestinoId)
                .orElseThrow(() -> new RuntimeException("Insumo destino no encontrado."));

        Usuario usuario = usuarioRepository.findById(usuarioId)
                .orElseThrow(() -> new RuntimeException("Usuario no encontrado."));

        if (destino.getIngredientesPreparacion() == null || destino.getIngredientesPreparacion().isEmpty()) {
            throw new RuntimeException("Este insumo no tiene una sub-receta configurada para ser producido.");
        }

        // 1. Validar que haya suficiente stock de todos los ingredientes antes de descontar
        for (SubReceta sub : destino.getIngredientesPreparacion()) {
            BigDecimal cantidadRequerida = sub.getCantidad().multiply(cantidadAProducir);
            Insumo ingrediente = sub.getIngrediente();

            if (ingrediente.getStockActual().compareTo(cantidadRequerida) < 0) {
                throw new RuntimeException("Stock insuficiente de '" + ingrediente.getNombre() + 
                        "'. Se requieren " + cantidadRequerida + " " + ingrediente.getUnidadMedida() + 
                        " pero hay " + ingrediente.getStockActual());
            }
        }

        BigDecimal costoTotalProduccion = BigDecimal.ZERO;
        // Mantener el cálculo original sin redondear entre renglones; solo los
        // valores escritos imitan la coerción NUMERIC(10,2) de V8.
        Map<Long, BigDecimal> saldosCalculados = new HashMap<>();

        // 2. Descontar ingredientes y registrar movimientos
        for (SubReceta sub : destino.getIngredientesPreparacion()) {
            BigDecimal cantidadRequerida = sub.getCantidad().multiply(cantidadAProducir);
            Insumo ingrediente = sub.getIngrediente();

            // Descontar
            BigDecimal siguiente = saldosCalculados.getOrDefault(ingrediente.getId(),
                    ingrediente.getStockActual()).subtract(cantidadRequerida);
            saldosCalculados.put(ingrediente.getId(), siguiente);
            ingrediente.setStockActual(LegacyInventoryPrecision.forStorage(siguiente));
            insumoRepository.save(ingrediente);

            // Costo parcial
            costoTotalProduccion = costoTotalProduccion.add(ingrediente.getCostoUnitario().multiply(cantidadRequerida));

            // Registrar movimiento de salida por transformación
            MovimientoInventario movSalida = new MovimientoInventario();
            movSalida.setInsumo(ingrediente);
            movSalida.setUsuario(usuario);
            movSalida.setTipoMovimiento("SALIDA_PRODUCCION");
            movSalida.setCantidad(LegacyInventoryPrecision.forStorage(cantidadRequerida));
            movSalida.setFecha(LocalDateTime.now());
            movSalida.setComentario("Transformación para producir " + cantidadAProducir + " " + destino.getUnidadMedida() + " de " + destino.getNombre());
            movimientoInventarioRepository.save(movSalida);
        }

        // 3. Aumentar stock del insumo producido
        BigDecimal saldoDestino = saldosCalculados.getOrDefault(destino.getId(),
                destino.getStockActual()).add(cantidadAProducir);
        destino.setStockActual(LegacyInventoryPrecision.forStorage(saldoDestino));
        
        // Calcular el nuevo costo unitario del insumo producido
        // Se puede hacer un promedio ponderado o simplemente reemplazar por el costo del lote
        BigDecimal costoUnitarioProduccion = costoTotalProduccion.divide(cantidadAProducir, 2, java.math.RoundingMode.HALF_UP);
        destino.setCostoUnitario(costoUnitarioProduccion); // Actualiza el costo dinámicamente

        insumoRepository.save(destino);

        // Registrar movimiento de entrada por transformación
        MovimientoInventario movEntrada = new MovimientoInventario();
        movEntrada.setInsumo(destino);
        movEntrada.setUsuario(usuario);
        movEntrada.setTipoMovimiento("ENTRADA_PRODUCCION");
        movEntrada.setCantidad(LegacyInventoryPrecision.forStorage(cantidadAProducir));
        movEntrada.setFecha(LocalDateTime.now());
        movEntrada.setComentario("Producción interna finalizada.");
        movimientoInventarioRepository.save(movEntrada);

        auditoriaService.registrarLog("INVENTARIO", "PRODUCCION", 
                "Se produjeron " + cantidadAProducir + " " + destino.getUnidadMedida() + " de " + destino.getNombre());
    }
}
