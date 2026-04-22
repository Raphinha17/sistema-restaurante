package com.tuapp.restaurante.services;

import com.tuapp.restaurante.models.*;
import com.tuapp.restaurante.repositories.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Service
public class VentaService {


    public VentaService(ProductoRepository productoRepository, InsumoRepository insumoRepository, MovimientoInventarioRepository movimientoInventarioRepository, VentaRepository ventaRepository, UsuarioRepository usuarioRepository, AuditoriaService auditoriaService) {
        this.productoRepository = productoRepository;
        this.insumoRepository = insumoRepository;
        this.movimientoInventarioRepository = movimientoInventarioRepository;
        this.ventaRepository = ventaRepository;
        this.usuarioRepository = usuarioRepository;
        this.auditoriaService = auditoriaService;
    }

    private final ProductoRepository productoRepository;
    private final InsumoRepository insumoRepository;
    private final MovimientoInventarioRepository movimientoInventarioRepository;
    private final VentaRepository ventaRepository;
    private final UsuarioRepository usuarioRepository;
    private final AuditoriaService auditoriaService;

    @Transactional
    public Venta procesarVentasMultiples(List<Long> productoIds, List<Integer> cantidades, List<String> notas,
                                         Long usuarioId, String metodoPago,
                                         java.math.BigDecimal montoEfectivo, java.math.BigDecimal montoTarjeta) {
        if (productoIds.isEmpty()) throw new RuntimeException("No hay productos seleccionados.");

        Usuario usuario = usuarioRepository.findById(usuarioId)
                .orElseThrow(() -> new RuntimeException("Usuario no encontrado."));
        
        Venta venta = new Venta();
        venta.setFecha(LocalDateTime.now());
        venta.setUsuario(usuario);
        venta.setTotal(BigDecimal.ZERO);
        venta.setDetalles(new ArrayList<>());
        venta.setMetodoPago(metodoPago != null ? metodoPago : "EFECTIVO");
        venta.setMontoEfectivo(montoEfectivo != null ? montoEfectivo : BigDecimal.ZERO);
        venta.setMontoTarjeta(montoTarjeta != null ? montoTarjeta : BigDecimal.ZERO);

        BigDecimal totalAcumulado = BigDecimal.ZERO;

        for (int i = 0; i < productoIds.size(); i++) {
            Long pId = productoIds.get(i);
            Integer cant = cantidades.get(i);
            String nota = (notas != null && notas.size() > i) ? notas.get(i) : null;
            BigDecimal bCant = new BigDecimal(cant);
            Producto producto = productoRepository.findById(pId)
                    .orElseThrow(() -> new RuntimeException("Producto no encontrado: ID " + pId));

            // Descontar inventario
            procesarVentaInventario(producto, cant, usuario);

            // Crear detalle de venta
            DetalleVenta detalle = new DetalleVenta();
            detalle.setVenta(venta);
            detalle.setProducto(producto);
            detalle.setCantidad(cant);
            detalle.setPrecioUnidad(producto.getPrecioVenta());
            detalle.setNotas(nota);
            
            BigDecimal subtotal = producto.getPrecioVenta().multiply(bCant);
            detalle.setSubtotal(subtotal);

            venta.getDetalles().add(detalle);
            totalAcumulado = totalAcumulado.add(subtotal);
        }

        venta.setTotal(totalAcumulado);
        
        // ALERTA DE ALTO VALOR (> $1000)
        if (totalAcumulado.compareTo(new BigDecimal("1000")) > 0) {
            auditoriaService.registrarLog("POS", "VENTA_ALTO_VALOR", 
                    "Venta de alto valor registrada: $" + totalAcumulado + ". Cajero: " + usuario.getUsername());
        }

        // Calcular cambio solo aplica a efectivo
        BigDecimal totalPagadoEfectivo = venta.getMontoEfectivo();
        BigDecimal porCobrarEnEfectivo = totalAcumulado.subtract(venta.getMontoTarjeta());
        BigDecimal cambio = totalPagadoEfectivo.subtract(porCobrarEnEfectivo);
        venta.setCambio(cambio.compareTo(BigDecimal.ZERO) > 0 ? cambio : BigDecimal.ZERO);
        
        return ventaRepository.save(venta);
    }

    private void procesarVentaInventario(Producto producto, Integer cantidadVendida, Usuario usuario) {
        BigDecimal cantVendida = new BigDecimal(cantidadVendida);

        // 1. Validar stock técnico
        for (Receta rec : producto.getIngredientes()) {
            BigDecimal requerido = rec.getCantidad().multiply(cantVendida);
            if (rec.getInsumo().getStockActual().compareTo(requerido) < 0) {
                throw new RuntimeException("Stock insuficiente de: " + rec.getInsumo().getNombre() + 
                    " (Faltan " + requerido.subtract(rec.getInsumo().getStockActual()) + " " + rec.getInsumo().getUnidadMedida() + ")");
            }
        }

        // 2. Ejecutar descuento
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
            mov.setComentario("Venta ticket: " + cantidadVendida + "x " + producto.getNombre());

            movimientoInventarioRepository.save(mov);

            // ALERTA DE STOCK CRITICO
            if (insumo.getStockActual().compareTo(insumo.getStockMinimo()) <= 0) {
                auditoriaService.registrarLog("INVENTARIO", "STOCK_CRITICO", 
                        "El insumo '" + insumo.getNombre() + "' llegó a stock crítico: " + insumo.getStockActual() + " " + insumo.getUnidadMedida());
            }
        }
    }

    @Transactional
    public Venta procesarVenta(Long productoId, Integer cantidadVendida, String nota, Long usuarioId) {
        return procesarVentasMultiples(List.of(productoId), List.of(cantidadVendida), 
                List.of(nota != null ? nota : ""), usuarioId, "EFECTIVO", BigDecimal.ZERO, BigDecimal.ZERO);
    }
}
