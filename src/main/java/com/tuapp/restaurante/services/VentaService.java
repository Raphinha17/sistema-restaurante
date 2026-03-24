package com.tuapp.restaurante.services;

import com.tuapp.restaurante.models.Insumo;
import com.tuapp.restaurante.models.MovimientoInventario;
import com.tuapp.restaurante.models.Producto;
import com.tuapp.restaurante.models.Receta;
import com.tuapp.restaurante.models.Usuario;
import com.tuapp.restaurante.repositories.InsumoRepository;
import com.tuapp.restaurante.repositories.MovimientoInventarioRepository;
import com.tuapp.restaurante.repositories.ProductoRepository;
import com.tuapp.restaurante.repositories.UsuarioRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class VentaService {

    private final ProductoRepository productoRepository;
    private final InsumoRepository insumoRepository;
    private final MovimientoInventarioRepository movimientoInventarioRepository;
    private final UsuarioRepository usuarioRepository;

    @Transactional
    public void procesarVenta(Long productoId, Integer cantidadVendida, Long usuarioId) {

        Producto producto = productoRepository.findById(productoId)
                .orElseThrow(() -> new RuntimeException("Producto no encontrado."));

        Usuario usuario = usuarioRepository.findById(usuarioId)
                .orElseThrow(() -> new RuntimeException("Usuario no encontrado."));

        BigDecimal cantVendida = new BigDecimal(cantidadVendida);

        // Validar primero si hay stock suficente de TODOS los insumos
        if (producto.getIngredientes() == null || producto.getIngredientes().isEmpty()) {
            throw new RuntimeException("Este producto no tiene receta registrada, no puede descontar inventario.");
        }

        for (Receta rec : producto.getIngredientes()) {
            Insumo insumo = rec.getInsumo();
            BigDecimal requerido = rec.getCantidad().multiply(cantVendida);

            if (insumo.getStockActual().compareTo(requerido) < 0) {
                throw new RuntimeException("Stock Insuficiente. Faltan " +
                        requerido.subtract(insumo.getStockActual()) + " " + insumo.getUnidadMedida() +
                        " de '" + insumo.getNombre() + "'.");
            }
        }

        // Si pasó la validación, procedemos a descontar físicamente.
        for (Receta rec : producto.getIngredientes()) {
            Insumo insumo = rec.getInsumo();
            BigDecimal aDescontar = rec.getCantidad().multiply(cantVendida);

            insumo.setStockActual(insumo.getStockActual().subtract(aDescontar));
            insumoRepository.save(insumo);

            MovimientoInventario mov = new MovimientoInventario();
            mov.setInsumo(insumo);
            mov.setUsuario(usuario);
            mov.setTipoMovimiento("SALIDA_VENTA");
            mov.setCantidad(aDescontar);
            mov.setFecha(LocalDateTime.now());
            mov.setComentario("Venta automática de " + cantidadVendida + "x " + producto.getNombre());

            movimientoInventarioRepository.save(mov);
        }
    }
}
