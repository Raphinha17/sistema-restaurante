package com.tuapp.restaurante.inventory;

import com.tuapp.restaurante.models.Insumo;
import com.tuapp.restaurante.models.MovimientoInventario;
import com.tuapp.restaurante.models.Usuario;
import com.tuapp.restaurante.repositories.InsumoRepository;
import com.tuapp.restaurante.repositories.MovimientoInventarioRepository;
import com.tuapp.restaurante.repositories.UsuarioRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Primitiva interna 5A.5a; ningún flujo operativo la invoca todavía. */
@Service
public class InventoryChangeApplier {
    private final JdbcTemplate db;
    private final InsumoRepository insumos;
    private final MovimientoInventarioRepository movimientos;
    private final UsuarioRepository usuarios;

    public InventoryChangeApplier(JdbcTemplate db, InsumoRepository insumos,
                                  MovimientoInventarioRepository movimientos, UsuarioRepository usuarios) {
        this.db = db;
        this.insumos = insumos;
        this.movimientos = movimientos;
        this.usuarios = usuarios;
    }

    public enum Type {
        ENTRADA(true), SALIDA(false), MERMA(false), SALIDA_VENTA(false),
        ENTRADA_PRODUCCION(true), SALIDA_PRODUCCION(false);

        private final boolean incoming;
        Type(boolean incoming) { this.incoming = incoming; }
    }

    /** Cantidad positiva y tipo causal; nunca un stock absoluto ni un AJUSTE genérico. */
    public record Command(UUID operationId, Long insumoId, Type type, BigDecimal quantity,
                          BaseUnit unit, Long actorId, String causalOrigin,
                          String causalReference, String comment) {
        public Command {
            Objects.requireNonNull(operationId, "operationId obligatorio");
            if (insumoId == null || insumoId <= 0) throw new IllegalArgumentException("Insumo obligatorio");
            Objects.requireNonNull(type, "Tipo causal obligatorio");
            if (actorId == null || actorId <= 0) throw new IllegalArgumentException("Actor obligatorio");
            if (causalOrigin == null || causalOrigin.isBlank() || causalOrigin.length() > 100) {
                throw new IllegalArgumentException("Origen causal inválido");
            }
            if (causalReference == null || causalReference.isBlank() || causalReference.length() > 200) {
                throw new IllegalArgumentException("Referencia causal inválida");
            }
        }
    }

    /** resultingStock es un dato de auditoría del movimiento, no otro saldo autoritativo. */
    public record Result(Long movementId, Long insumoId, BigDecimal resultingStock) {}

    @Transactional
    public Result apply(Command command) {
        return applyInsideTransaction(command, true);
    }

    /** Los comandos de varios insumos adquieren sus bloqueos en orden de ID. */
    @Transactional
    public List<Result> applyAll(List<Command> commands) {
        Objects.requireNonNull(commands, "Comandos obligatorios");
        List<IndexedCommand> ordered = new ArrayList<>();
        for (int i = 0; i < commands.size(); i++) {
            ordered.add(new IndexedCommand(i, Objects.requireNonNull(commands.get(i), "Comando obligatorio")));
        }
        ordered.sort(Comparator.comparing((IndexedCommand item) -> item.command().insumoId())
                .thenComparing(item -> item.command().operationId())
                .thenComparingInt(IndexedCommand::index));
        // Reservar todas las claves idempotentes antes de tomar filas evita que
        // lotes concurrentes esperen una clave mientras retienen otro insumo.
        ordered.stream().map(item -> operationLockKey(item.command().operationId()))
                .distinct().sorted().forEach(this::lockOperationKey);
        Result[] results = new Result[commands.size()];
        for (IndexedCommand item : ordered) {
            results[item.index()] = applyInsideTransaction(item.command(), false);
        }
        return List.of(results);
    }

    private record IndexedCommand(int index, Command command) {}

    private Result applyInsideTransaction(Command command, boolean acquireOperationLock) {
        Objects.requireNonNull(command, "Comando obligatorio");
        BigDecimal quantity = InventoryNumbers.base(command.quantity());
        if (quantity.signum() == 0) throw new IllegalArgumentException("La cantidad debe ser mayor que cero");
        String fingerprint = fingerprint(command, quantity);

        // Serializa reintentos incluso si el mismo UUID apunta a otro insumo.
        if (acquireOperationLock) lockOperation(command.operationId());
        var existing = movimientos.findByOperationId(command.operationId());
        if (existing.isPresent()) {
            MovimientoInventario movement = existing.get();
            if (!fingerprint.equals(movement.getOperationFingerprint())) {
                throw new IllegalArgumentException("operationId reutilizado con otro comando");
            }
            return new Result(movement.getId(), command.insumoId(), movement.getResultingStock());
        }

        // PESSIMISTIC_WRITE bloquea solo este insumo antes de leer stock; al usar
        // la entidad administrada no dejamos desincronizado el contexto JPA del caller.
        Insumo insumo = insumos.lockById(command.insumoId())
                .orElseThrow(() -> new IllegalArgumentException("Insumo no encontrado"));
        BaseUnit storedUnit = baseUnitOf(insumo);
        if (storedUnit != command.unit()) {
            throw new IllegalArgumentException("La unidad del comando difiere de la unidad base del insumo");
        }
        BigDecimal current;
        if (storedUnit == null) {
            if (insumo.getEstadoInventario5a() != Inventory5AStatus.PENDIENTE) {
                throw new IllegalStateException("Solo PENDIENTE puede carecer de unidad base");
            }
            // Compatibilidad aislada: el legado sin unidad continúa en escala 2.
            legacy(quantity);
            current = legacy(insumo.getStockActual());
        } else {
            current = InventoryNumbers.base(insumo.getStockActual());
        }

        BigDecimal next = command.type().incoming ? current.add(quantity) : current.subtract(quantity);
        if (next.signum() < 0) throw new IllegalArgumentException("Stock insuficiente");
        next = storedUnit == null ? legacy(next) : InventoryNumbers.base(next);
        next = InventoryNumbers.base(next);
        Usuario actor = usuarios.findById(command.actorId())
                .orElseThrow(() -> new IllegalArgumentException("Actor no encontrado"));

        insumo.setStockActual(next);
        MovimientoInventario movement = new MovimientoInventario();
        movement.setInsumo(insumo);
        movement.setUsuario(actor);
        movement.setTipoMovimiento(command.type().name());
        movement.setCantidad(quantity);
        movement.setComentario(command.comment());
        movement.setOperationId(command.operationId());
        movement.setOperationFingerprint(fingerprint);
        movement.setCausalOrigin(command.causalOrigin());
        movement.setCausalReference(command.causalReference());
        movement.setResultingStock(next);
        MovimientoInventario saved = movimientos.saveAndFlush(movement);
        return new Result(saved.getId(), insumo.getId(), next);
    }

    private static BaseUnit baseUnitOf(Insumo insumo) {
        if (insumo.getUnidadBaseFamilia() == null && insumo.getUnidadBaseCodigo() == null) return null;
        for (BaseUnit candidate : BaseUnit.values()) {
            if (candidate.family() == insumo.getUnidadBaseFamilia()
                    && candidate.symbol().equals(insumo.getUnidadBaseCodigo())) return candidate;
        }
        throw new IllegalStateException("Unidad base del insumo inválida");
    }

    private void lockOperation(UUID operationId) {
        lockOperationKey(operationLockKey(operationId));
    }

    private static long operationLockKey(UUID operationId) {
        return operationId.getMostSignificantBits() ^ operationId.getLeastSignificantBits();
    }

    private void lockOperationKey(long key) {
        db.queryForObject("select pg_advisory_xact_lock(?) is null", Boolean.class, key);
    }

    private static BigDecimal legacy(BigDecimal value) {
        if (value == null) throw new IllegalArgumentException("Saldo heredado inexistente");
        try {
            BigDecimal scaled = value.setScale(2, RoundingMode.UNNECESSARY);
            if (scaled.precision() > 10) throw new IllegalArgumentException("Cantidad heredada fuera de rango");
            return scaled;
        } catch (ArithmeticException ex) {
            throw new IllegalArgumentException("El insumo sin unidad base admite dos decimales", ex);
        }
    }

    private static String fingerprint(Command command, BigDecimal quantity) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            add(digest, command.insumoId().toString());
            add(digest, command.type().name());
            add(digest, quantity.stripTrailingZeros().toPlainString());
            add(digest, command.unit() == null ? null : command.unit().name());
            add(digest, command.actorId().toString());
            add(digest, command.causalOrigin());
            add(digest, command.causalReference());
            add(digest, command.comment());
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 no disponible", ex);
        }
    }

    private static void add(MessageDigest digest, String value) {
        if (value == null) {
            digest.update(ByteBuffer.allocate(4).putInt(-1).array());
            return;
        }
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        digest.update(ByteBuffer.allocate(4).putInt(bytes.length).array());
        digest.update(bytes);
    }
}
