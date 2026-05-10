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


    public VentaService(ProductoRepository productoRepository, InsumoRepository insumoRepository, MovimientoInventarioRepository movimientoInventarioRepository, VentaRepository ventaRepository, UsuarioRepository usuarioRepository, AuditoriaService auditoriaService, MesaRepository mesaRepository, ClienteRepository clienteRepository) {
        this.productoRepository = productoRepository;
        this.insumoRepository = insumoRepository;
        this.movimientoInventarioRepository = movimientoInventarioRepository;
        this.ventaRepository = ventaRepository;
        this.usuarioRepository = usuarioRepository;
        this.auditoriaService = auditoriaService;
        this.mesaRepository = mesaRepository;
        this.clienteRepository = clienteRepository;
    }

    private final ProductoRepository productoRepository;
    private final InsumoRepository insumoRepository;
    private final MovimientoInventarioRepository movimientoInventarioRepository;
    private final VentaRepository ventaRepository;
    private final UsuarioRepository usuarioRepository;
    private final AuditoriaService auditoriaService;
    private final MesaRepository mesaRepository;
    private final ClienteRepository clienteRepository;

    @Transactional
    public Venta procesarVentasMultiples(List<Long> productoIds, List<Integer> cantidades, List<String> notas,
                                         Long usuarioId, String metodoPago,
                                         java.math.BigDecimal montoEfectivo, java.math.BigDecimal montoTarjeta,
                                         Long mesaId, Long clienteId, List<Boolean> esCanjeado) {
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

        Mesa mesa = null;
        if (mesaId != null) {
            mesa = mesaRepository.findById(mesaId).orElse(null);
            venta.setMesa(mesa);
        }

        Cliente cliente = null;
        if (clienteId != null) {
            cliente = clienteRepository.findById(clienteId).orElse(null);
            venta.setCliente(cliente);
        }

        BigDecimal totalAcumulado = BigDecimal.ZERO;
        int puntosAcumulados = 0;
        int puntosACostear = 0;

        for (int i = 0; i < productoIds.size(); i++) {
            Long pId = productoIds.get(i);
            Integer cant = cantidades.get(i);
            boolean canjeado = (esCanjeado != null && esCanjeado.size() > i) ? esCanjeado.get(i) : false;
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
            detalle.setCanjeado(canjeado);
            
            BigDecimal subtotal;
            if (canjeado) {
                if (producto.getPuntosPrecio() == null || producto.getPuntosPrecio() <= 0) {
                    throw new RuntimeException("El producto " + producto.getNombre() + " no es canjeable por puntos.");
                }
                puntosACostear += (producto.getPuntosPrecio() * cant);
                detalle.setPrecioUnidad(BigDecimal.ZERO);
                subtotal = BigDecimal.ZERO;
            } else {
                detalle.setPrecioUnidad(producto.getPrecioVenta());
                subtotal = producto.getPrecioVenta().multiply(bCant);
                
                if (producto.getPuntosOtorgados() != null) {
                    puntosAcumulados += (producto.getPuntosOtorgados() * cant);
                }
            }
            
            detalle.setSubtotal(subtotal);
            detalle.setNotas(nota);

            venta.getDetalles().add(detalle);
            totalAcumulado = totalAcumulado.add(subtotal);
        }

        if (puntosACostear > 0) {
            if (cliente == null) throw new RuntimeException("Debe seleccionar un cliente para realizar canjes.");
            if (cliente.getPuntos() < puntosACostear) {
                throw new RuntimeException("El cliente " + cliente.getNombre() + " no tiene puntos suficientes. Requiere: " + puntosACostear + ", Tiene: " + cliente.getPuntos());
            }
            cliente.setPuntos(cliente.getPuntos() - puntosACostear);
        }

        venta.setTotal(totalAcumulado);
        venta.setPuntosGanados(puntosAcumulados);
        venta.setPuntosCanjeados(puntosACostear);
        
        if (cliente != null) {
            cliente.setPuntos((cliente.getPuntos() != null ? cliente.getPuntos() : 0) + puntosAcumulados);
            cliente.setTotalGastado(cliente.getTotalGastado().add(totalAcumulado));
            clienteRepository.save(cliente);
        }
        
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
        
        Venta ventaGuardada = ventaRepository.save(venta);
        
        // Si hay una mesa asociada, cambiar su estado a SUCIA y limpiar la venta actual
        if (mesa != null) {
            mesa.setEstado("SUCIA");
            mesa.setHoraApertura(null);
            mesa.setMozo(null);
            mesa.setVentaActual(null);
            mesaRepository.save(mesa);
        }
        
        return ventaGuardada;
    }

    private void procesarVentaInventario(Producto producto, Integer cantidadVendida, Usuario usuario) {
        BigDecimal cantVendida = new BigDecimal(cantidadVendida);

        // ── Rama A: Producto de REVENTA (descuenta insumo directamente, sin receta) ──
        if (producto.isEsReventa()) {
            Insumo insumo = producto.getInsumoReventa();
            if (insumo == null) {
                throw new RuntimeException("El producto de reventa '" + producto.getNombre() + "' no tiene un insumo vinculado. Edítalo y selecciona el insumo correspondiente.");
            }
            if (insumo.getStockActual().compareTo(cantVendida) < 0) {
                throw new RuntimeException("Stock insuficiente de: " + insumo.getNombre() +
                    " (Disponible: " + insumo.getStockActual() + " " + insumo.getUnidadMedida() + ")");
            }
            insumo.setStockActual(insumo.getStockActual().subtract(cantVendida));
            insumoRepository.save(insumo);

            MovimientoInventario mov = new MovimientoInventario();
            mov.setInsumo(insumo);
            mov.setUsuario(usuario);
            mov.setTipoMovimiento("SALIDA_VENTA");
            mov.setCantidad(cantVendida);
            mov.setFecha(LocalDateTime.now());
            mov.setComentario("Reventa: " + cantidadVendida + "x " + producto.getNombre());
            movimientoInventarioRepository.save(mov);

            if (insumo.getStockActual().compareTo(insumo.getStockMinimo()) <= 0) {
                auditoriaService.registrarLog("INVENTARIO", "STOCK_CRITICO",
                        "El insumo '" + insumo.getNombre() + "' llegó a stock crítico: " + insumo.getStockActual() + " " + insumo.getUnidadMedida());
            }
            return; // ← sale aquí, no procesa receta
        }

        // ── Rama B: Producto PREPARADO (descuenta ingredientes de la receta) ──

        // 1. Validar stock de todos los ingredientes antes de descontar
        for (Receta rec : producto.getIngredientes()) {
            BigDecimal requerido = rec.getCantidad().multiply(cantVendida);
            if (rec.getInsumo().getStockActual().compareTo(requerido) < 0) {
                throw new RuntimeException("Stock insuficiente de: " + rec.getInsumo().getNombre() +
                    " (Faltan " + requerido.subtract(rec.getInsumo().getStockActual()) + " " + rec.getInsumo().getUnidadMedida() + ")");
            }
        }

        // 2. Ejecutar descuento ingrediente por ingrediente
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

            if (insumo.getStockActual().compareTo(insumo.getStockMinimo()) <= 0) {
                auditoriaService.registrarLog("INVENTARIO", "STOCK_CRITICO",
                        "El insumo '" + insumo.getNombre() + "' llegó a stock crítico: " + insumo.getStockActual() + " " + insumo.getUnidadMedida());
            }
        }
    }

    @Transactional
    public Venta procesarVenta(Long productoId, Integer cantidadVendida, String nota, Long usuarioId) {
        return procesarVentasMultiples(List.of(productoId), List.of(cantidadVendida), 
                List.of(nota != null ? nota : ""), usuarioId, "EFECTIVO", BigDecimal.ZERO, BigDecimal.ZERO, null, null, List.of(false));
    }
}
