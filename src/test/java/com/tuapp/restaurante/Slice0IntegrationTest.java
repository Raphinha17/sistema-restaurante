package com.tuapp.restaurante;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import com.tuapp.restaurante.services.VentaService;

import java.nio.file.Files;
import java.nio.file.Path;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Contratos del comportamiento heredado. Solo funciona contra la BD descartable de slice0-test.sh. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("slice0")
class Slice0IntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired PasswordEncoder encoder;
    @Autowired Flyway flyway;
    @Autowired VentaService ventaService;

    @BeforeEach
    void datosSinteticosNuevos() {
        String database = db.queryForObject("select current_database()", String.class);
        assertThat(database).isEqualTo("ventro_slice0");
        List<String> tables = db.queryForList(
                "select tablename from pg_tables where schemaname='public' " +
                "and tablename not in ('flyway_schema_history','deployment_identity','pos_sale_request') order by tablename", String.class);
        assertThat(tables).hasSize(18);
        db.execute("TRUNCATE TABLE pos_sale_request");
        db.execute("TRUNCATE TABLE " + tables.stream().map(t -> "public.\"" + t + "\"")
                .reduce((a, b) -> a + ", " + b).orElseThrow() + " RESTART IDENTITY CASCADE");
        for (String role : List.of("ADMIN", "GERENTE", "MESERO", "COCINERO")) {
            db.update("insert into usuario(username,password,nombre_completo,rol,activo) values (?,?,?,?,true)",
                    role.toLowerCase(), encoder.encode("synthetic-pass"), "Prueba " + role, "ROLE_" + role);
        }
    }

    private SecurityMockMvcRequestPostProcessors.UserRequestPostProcessor admin() {
        return user("admin").roles("ADMIN");
    }

    private long id(String sql, Object... args) { return db.queryForObject(sql, Long.class, args); }
    private long count(String table) { return db.queryForObject("select count(*) from " + table, Long.class); }
    private BigDecimal money(String sql, Object... args) { return db.queryForObject(sql, BigDecimal.class, args); }
    private void amount(String expected, BigDecimal actual) {
        assertThat(actual).isEqualByComparingTo(expected);
    }

    private long ingredient(String name, String stock) {
        return id("insert into insumo(nombre,unidad_medida,costo_unitario,stock_actual,stock_minimo,activo) " +
                "values (?,'unidad',5,?::numeric,0,true) returning id", name, stock);
    }

    private long product(String name, String price, int points, int cost, long ingredient) {
        long p = id("insert into producto(nombre,precio_venta,puntos_otorgados,puntos_precio,activo,es_reventa) " +
                "values (?,?::numeric,?,?,true,false) returning id", name, price, points, cost);
        db.update("insert into receta(producto_id,insumo_id,cantidad) values (?,?,2)", p, ingredient);
        return p;
    }

    private MvcResult sale(long product, int qty, String method, String cash, String card,
                           Long client, Long table, boolean redeemed) throws Exception {
        return saleWithKey(product, qty, method, cash, card, client, table, redeemed, UUID.randomUUID().toString());
    }

    private MvcResult saleWithKey(long product, int qty, String method, String cash, String card,
                           Long client, Long table, boolean redeemed, String key) throws Exception {
        var request = post("/pos/venta-multiple").with(admin()).with(csrf())
                .param("productoId", Long.toString(product))
                .param("cantidadVendida", Integer.toString(qty))
                .param("notas", "sin sal")
                .param("metodoPago", method)
                .param("montoEfectivo", cash)
                .param("montoTarjeta", card)
                .param("idempotencyKey", key)
                .param("esCanjeado", Boolean.toString(redeemed));
        if (client != null) request.param("clienteId", client.toString());
        if (table != null) request.param("mesaId", table.toString());
        return mvc.perform(request).andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/pos")).andReturn();
    }

    @Test
    void flywayCreoEsquemaYRepetirNoCambiaNada() {
        assertThat(db.queryForList("select version from flyway_schema_history where success=true order by installed_rank", String.class))
                .containsExactly("1", "2", "3");
        assertThat(flyway.migrate().migrationsExecuted).isZero();
        assertThat(db.queryForObject("select count(*) from flyway_schema_history", Long.class)).isEqualTo(3);
    }

    @Test
    void migracionInterrumpidaRevierteDdlYPermiteReintento() {
        db.execute("drop schema if exists slice1_abort cascade");
        db.execute("create schema slice1_abort");
        try {
            Flyway failing = Flyway.configure().dataSource(db.getDataSource())
                    .schemas("slice1_abort").defaultSchema("slice1_abort")
                    .locations("classpath:db/slice1-abort").load();
            assertThatThrownBy(failing::migrate).isInstanceOf(FlywayException.class);
            assertThat(db.queryForObject("select to_regclass('slice1_abort.partial')", String.class)).isNull();

            Flyway retry = Flyway.configure().dataSource(db.getDataSource())
                    .schemas("slice1_abort").defaultSchema("slice1_abort")
                    .locations("classpath:db/slice1-retry").load();
            assertThat(retry.migrate().migrationsExecuted).isEqualTo(1);
            assertThat(db.queryForObject("select to_regclass('slice1_abort.partial')", String.class))
                    .isEqualTo("slice1_abort.partial");
        } finally {
            db.execute("drop schema if exists slice1_abort cascade");
        }
    }

    @Test
    void autenticacionRealRolesYCsrf() throws Exception {
        mvc.perform(get("/dashboard")).andExpect(status().is3xxRedirection());
        mvc.perform(post("/login").param("username", "admin").param("password", "synthetic-pass"))
                .andExpect(status().isForbidden());
        MvcResult login = mvc.perform(post("/login").with(csrf()).param("username", "admin")
                .param("password", "synthetic-pass"))
                .andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/dashboard"))
                .andReturn();
        mvc.perform(get("/dashboard").session((org.springframework.mock.web.MockHttpSession)
                login.getRequest().getSession(false))).andExpect(status().isOk());
        mvc.perform(post("/login").with(csrf()).param("username", "admin")
                .param("password", "wrong")).andExpect(redirectedUrl("/login?error=true"));
        db.update("update usuario set activo=false where username='gerente'");
        mvc.perform(post("/login").with(csrf()).param("username", "gerente")
                .param("password", "synthetic-pass"))
                .andExpect(redirectedUrl("/login?error=true"));
        db.update("update usuario set activo=true where username='gerente'");
        mvc.perform(get("/dashboard").with(user("gerente").roles("GERENTE"))).andExpect(status().isOk());
        mvc.perform(get("/insumos").with(user("mesero").roles("MESERO")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/pos").with(user("mesero").roles("MESERO"))).andExpect(status().isOk());
        mvc.perform(get("/kds/api/datos").with(user("cocinero").roles("COCINERO")))
                .andExpect(status().isOk());
        mvc.perform(get("/pos").with(user("cocinero").roles("COCINERO")))
                .andExpect(status().isForbidden());
        // Ruta IA heredada: cae en anyRequest().authenticated(), accesible al mesero.
        mvc.perform(get("/ia/compras/api").with(user("mesero").roles("MESERO")))
                .andExpect(status().isOk());
    }

    @Test
    void desactivacionRevocaSesionYRememberMeNoEmiteCookie() throws Exception {
        MvcResult login = mvc.perform(post("/login").with(csrf())
                        .param("username", "admin").param("password", "synthetic-pass")
                        .param("remember-me", "on"))
                .andExpect(redirectedUrl("/dashboard")).andReturn();
        assertThat(login.getResponse().getCookies()).noneMatch(c -> c.getName().equals("remember-me"));
        MockHttpSession session = (MockHttpSession) login.getRequest().getSession(false);
        mvc.perform(get("/dashboard").session(session)).andExpect(status().isOk());
        db.update("update usuario set activo=false where username='admin'");
        mvc.perform(get("/dashboard").session(session))
                .andExpect(redirectedUrl("/login?expired=true"));
        assertThat(session.isInvalid()).isTrue();
        mvc.perform(get("/dashboard").cookie(new jakarta.servlet.http.Cookie("remember-me", "antiguo")))
                .andExpect(redirectedUrlPattern("**/login"));
        mvc.perform(post("/login").with(csrf()).param("username", "admin")
                .param("password", "synthetic-pass"))
                .andExpect(redirectedUrl("/login?error=true"));
    }

    @Test
    void logoutYRolesActuales() throws Exception {
        MvcResult login = mvc.perform(post("/login").with(csrf())
                        .param("username", "mesero").param("password", "synthetic-pass"))
                .andExpect(redirectedUrl("/pos")).andReturn();
        MockHttpSession session = (MockHttpSession) login.getRequest().getSession(false);
        mvc.perform(get("/pos").session(session)).andExpect(status().isOk());
        mvc.perform(post("/logout").session(session).with(csrf()))
                .andExpect(redirectedUrl("/login?logout=true"));
        assertThat(session.isInvalid()).isTrue();
        mvc.perform(get("/usuarios").with(user("gerente").roles("GERENTE")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/usuarios").with(admin())).andExpect(status().isOk());
        mvc.perform(get("/kds").with(user("mesero").roles("MESERO")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/kds").with(user("cocinero").roles("COCINERO")))
                .andExpect(status().isOk());
    }

    @Test
    void fotosSeEscribenYLeenEnRaizDelDespliegue() throws Exception {
        Path root = Path.of("/tmp/ventro-slice0-uploads");
        MvcResult saved = mvc.perform(multipart("/productos/guardar")
                        .file(new MockMultipartFile("foto", "foto.png", "image/png", new byte[]{1, 2, 3}))
                        .with(admin()).with(csrf())
                        .header("X-Tenant-ID", "otro-restaurante")
                        .header("Host", "otro.invalid")
                        .param("nombre", "Foto sintética").param("precioVenta", "12"))
                .andExpect(redirectedUrl("/productos")).andReturn();
        assertThat(saved.getFlashMap().get("mensajeError")).isNull();
        String url = db.queryForObject("select imagen_url from producto where nombre='Foto sintética'", String.class);
        assertThat(url).startsWith("/uploads/");
        Path file = root.resolve(url.substring("/uploads/".length()));
        try {
            assertThat(Files.readAllBytes(file)).containsExactly(1, 2, 3);
            mvc.perform(get(url).header("X-Tenant-ID", "otro-restaurante")
                    .header("Host", "otro.invalid")).andExpect(status().isOk())
                    .andExpect(content().bytes(new byte[]{1, 2, 3}));
        } finally {
            Files.deleteIfExists(file);
        }
    }

    @Test
    void altasCatalogoRecetaYValidaciones() throws Exception {
        mvc.perform(post("/categorias/menu/guardar").with(admin()).with(csrf())
                .param("nombre", "Bebidas sintéticas"))
                .andExpect(redirectedUrl("/categorias/menu"));
        mvc.perform(post("/categorias/insumos/guardar").with(admin()).with(csrf())
                .param("nombre", "Ingredientes sintéticos"))
                .andExpect(redirectedUrl("/categorias/insumos"));
        long menu = id("select id from categoria where nombre='Bebidas sintéticas'");
        long inputs = id("select id from categoria where nombre='Ingredientes sintéticos'");
        assertThat(db.queryForObject("select tipo from categoria where id=?", String.class, menu)).isEqualTo("MENU");
        assertThat(db.queryForObject("select tipo from categoria where id=?", String.class, inputs)).isEqualTo("INSUMO");
        mvc.perform(post("/categorias/menu/guardar").with(admin()).with(csrf()).param("nombre", ""))
                .andExpect(status().isOk());
        assertThat(count("categoria")).isEqualTo(2);

        mvc.perform(post("/insumos/guardar").with(admin()).with(csrf())
                .param("nombre", "Agua sintética").param("unidadMedida", "L")
                .param("costoUnitario", "5").param("stockActual", "20")
                .param("stockMinimo", "0").param("categoria.id", Long.toString(inputs)))
                .andExpect(redirectedUrl("/insumos"));
        long i = id("select id from insumo where nombre='Agua sintética'");
        mvc.perform(post("/productos/guardar").with(admin()).with(csrf())
                .param("nombre", "Té sintético").param("precioVenta", "30")
                .param("puntosOtorgados", "2").param("puntosPrecio", "10")
                .param("categoria.id", Long.toString(menu)))
                .andExpect(redirectedUrl("/productos"));
        long p = id("select id from producto where nombre='Té sintético'");
        mvc.perform(post("/recetas/agregar").with(admin()).with(csrf())
                .param("producto.id", Long.toString(p)).param("insumo.id", Long.toString(i))
                .param("cantidad", "1.5"))
                .andExpect(redirectedUrl("/recetas/producto/" + p));
        amount("1.5", money("select cantidad from receta where producto_id=?", p));
        mvc.perform(post("/recetas/agregar").with(admin()).with(csrf())
                .param("producto.id", Long.toString(p)).param("insumo.id", Long.toString(i))
                .param("cantidad", "0"))
                .andExpect(redirectedUrl("/recetas/producto/" + p));
        assertThat(count("receta")).isEqualTo(1);
    }

    @Test
    void ventaEfectivoStockMovimientoKdsYRollback() throws Exception {
        long i = ingredient("Harina", "10");
        long p = product("Pan", "25", 0, 0, i);
        MvcResult ok = sale(p, 2, "EFECTIVO", "60", "0", null, null, false);
        assertThat(ok.getFlashMap().get("mensajeExito")).isNotNull();
        long v = id("select id from ventas");
        amount("50", money("select total from ventas where id=?", v));
        amount("10", money("select cambio from ventas where id=?", v));
        amount("6", money("select stock_actual from insumo where id=?", i));
        amount("4", money("select cantidad from movimiento_inventario where insumo_id=?", i));
        assertThat(db.queryForObject("select tipo_movimiento from movimiento_inventario", String.class))
                .isEqualTo("SALIDA_VENTA");
        assertThat(db.queryForObject("select estado from venta_detalles", String.class)).isEqualTo("PENDIENTE");
        mvc.perform(get("/kds/api/datos").with(admin())).andExpect(status().isOk())
                .andExpect(jsonPath("$.stats.pendientes").value(1))
                .andExpect(jsonPath("$.pedidos[0].productoNombre").value("Pan"));

        MvcResult error = sale(p, 4, "EFECTIVO", "100", "0", null, null, false);
        assertThat(error.getFlashMap().get("mensajeError").toString()).contains("Stock insuficiente");
        assertThat(count("ventas")).isEqualTo(1);
        assertThat(count("movimiento_inventario")).isEqualTo(1);
        amount("6", money("select stock_actual from insumo where id=?", i));
    }

    @Test
    void pagosTarjetaMixtoYRechazoDePagoInsuficiente() throws Exception {
        long i = ingredient("Leche", "30");
        long p = product("Café", "20", 0, 0, i);
        sale(p, 1, "TARJETA", "0", "20", null, null, false);
        sale(p, 1, "MIXTO", "7", "13", null, null, false);
        assertThat(db.queryForList("select metodo_pago from ventas order by id", String.class))
                .containsExactly("TARJETA", "MIXTO");
        amount("7", money("select monto_efectivo from ventas where metodo_pago='MIXTO'"));
        amount("13", money("select monto_tarjeta from ventas where metodo_pago='MIXTO'"));
        amount("0", money("select cambio from ventas where metodo_pago='MIXTO'"));
        MvcResult error = sale(p, 1, "EFECTIVO", "0", "0", null, null, false);
        assertThat(error.getFlashMap().get("mensajeError").toString()).contains("insuficiente");
        assertThat(count("ventas")).isEqualTo(2);
        amount("26", money("select stock_actual from insumo where id=?", i));
    }

    @Test
    void ventaRechazaEntradasInvalidasSinEfectosParciales() throws Exception {
        long i = ingredient("Harina", "4");
        long p = product("Pan", "20", 2, 0, i);
        for (MvcResult error : List.of(
                sale(p, -1, "EFECTIVO", "20", "0", null, null, false),
                sale(p, 1, "EFECTIVO", "19", "0", null, null, false),
                sale(p, 1, "TARJETA", "0", "19", null, null, false),
                sale(p, 1, "MIXTO", "5", "10", null, null, false),
                sale(p, 1, "OTRO", "20", "0", null, null, false),
                sale(p, 1, "EFECTIVO", "-1", "0", null, null, false),
                sale(p, 1, "EFECTIVO", "20.001", "0", null, null, false),
                sale(999999, 1, "EFECTIVO", "20", "0", null, null, false),
                sale(p, 3, "EFECTIVO", "60", "0", null, null, false))) {
            assertThat(error.getFlashMap().get("mensajeError")).isNotNull();
        }
        assertThat(count("ventas")).isZero();
        assertThat(count("venta_detalles")).isZero();
        assertThat(count("movimiento_inventario")).isZero();
        assertThat(count("pos_sale_request")).isZero();
        amount("4", money("select stock_actual from insumo where id=?", i));

        mvc.perform(post("/pos/venta-multiple").with(admin()).with(csrf())
                .param("idempotencyKey", UUID.randomUUID().toString())
                .param("productoId", Long.toString(p), Long.toString(p))
                .param("cantidadVendida", "1", "2")
                .param("metodoPago", "EFECTIVO").param("montoEfectivo", "60"))
                .andExpect(redirectedUrl("/pos"));
        assertThat(count("ventas")).isZero();
        amount("4", money("select stock_actual from insumo where id=?", i));

        MvcResult noKey = mvc.perform(post("/pos/venta-multiple").with(admin()).with(csrf())
                .param("productoId", Long.toString(p)).param("cantidadVendida", "1")
                .param("montoEfectivo", "20"))
                .andExpect(redirectedUrl("/pos")).andReturn();
        assertThat(noKey.getFlashMap().get("mensajeError").toString()).contains("idempotencia");
        assertThat(count("ventas")).isZero();

        MvcResult forgedTotal = mvc.perform(post("/pos/venta-multiple").with(admin()).with(csrf())
                .param("idempotencyKey", UUID.randomUUID().toString())
                .param("productoId", Long.toString(p)).param("cantidadVendida", "1")
                .param("precioUnidad", "0.01").param("total", "0.01")
                .param("metodoPago", "EFECTIVO").param("montoEfectivo", "20"))
                .andExpect(redirectedUrl("/pos")).andReturn();
        assertThat(forgedTotal.getFlashMap().get("mensajeExito")).isNotNull();
        amount("20", money("select total from ventas"));
        amount("2", money("select stock_actual from insumo where id=?", i));
    }

    @Test
    void reintentoIdempotenteNoDuplicaVentaStockNiPuntos() throws Exception {
        long i = ingredient("Arroz", "10");
        long p = product("Tazón", "20", 3, 0, i);
        long c = id("insert into clientes(nombre,tipo,puntos,saldo_credito,limite_credito,total_gastado,fecha_registro,activo) " +
                "values ('C','VIP',0,0,100,0,now(),true) returning id");
        String key = UUID.randomUUID().toString();
        MvcResult first = saleWithKey(p, 1, "EFECTIVO", "25", "0", c, null, false, key);
        MvcResult retry = saleWithKey(p, 1, "EFECTIVO", "25", "0", c, null, false, key);
        assertThat(first.getFlashMap().get("ultimoTicketId")).isEqualTo(retry.getFlashMap().get("ultimoTicketId"));
        assertThat(count("ventas")).isEqualTo(1);
        assertThat(count("movimiento_inventario")).isEqualTo(1);
        assertThat(count("pos_sale_request")).isEqualTo(1);
        amount("8", money("select stock_actual from insumo where id=?", i));
        assertThat(db.queryForObject("select puntos from clientes where id=?", Integer.class, c)).isEqualTo(3);
        MvcResult changed = saleWithKey(p, 1, "EFECTIVO", "20", "0", c, null, false, key);
        assertThat(changed.getFlashMap().get("mensajeError").toString()).contains("idempotencia");
        assertThat(count("ventas")).isEqualTo(1);
    }

    @Test
    void ventasConcurrentesNoSobrevendenInsumo() throws Exception {
        long i = ingredient("Última porción", "2");
        long p = product("Platillo", "20", 0, 0, i);
        long userId = id("select id from usuario where username='admin'");
        var start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var calls = new java.util.ArrayList<java.util.concurrent.Future<Boolean>>();
            for (int n = 0; n < 2; n++) {
                calls.add(pool.submit(() -> {
                    start.await();
                    try {
                        ventaService.procesarVentasMultiples(List.of(p), List.of(1), List.of(""), userId,
                                "EFECTIVO", new BigDecimal("20"), BigDecimal.ZERO, null, null,
                                List.of(false), UUID.randomUUID().toString());
                        return true;
                    } catch (IllegalArgumentException ex) {
                        assertThat(ex.getMessage()).contains("Stock insuficiente");
                        return false;
                    }
                }));
            }
            start.countDown();
            assertThat(List.of(calls.get(0).get(15, TimeUnit.SECONDS), calls.get(1).get(15, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);
        } finally {
            pool.shutdownNow();
        }
        assertThat(count("ventas")).isEqualTo(1);
        assertThat(count("movimiento_inventario")).isEqualTo(1);
        assertThat(count("pos_sale_request")).isEqualTo(1);
        amount("0", money("select stock_actual from insumo where id=?", i));
    }

    @Test
    void edicionDeInsumoConFormularioObsoletoNoReponeStock() throws Exception {
        long i = ingredient("Leche", "10");
        long p = product("Vaso", "20", 0, 0, i);
        sale(p, 1, "EFECTIVO", "20", "0", null, null, false);
        amount("8", money("select stock_actual from insumo where id=?", i));
        mvc.perform(post("/insumos/guardar").with(admin()).with(csrf())
                .param("id", Long.toString(i)).param("nombre", "Leche nueva")
                .param("unidadMedida", "unidad").param("costoUnitario", "5")
                .param("stockActual", "10").param("stockMinimo", "0"))
                .andExpect(redirectedUrl("/insumos"));
        amount("8", money("select stock_actual from insumo where id=?", i));
        assertThat(db.queryForObject("select nombre from insumo where id=?", String.class, i)).isEqualTo("Leche nueva");
    }

    @Test
    void puntosYCreditoRechazanSaldosInvalidos() throws Exception {
        long i = ingredient("Fruta", "10");
        long p = product("Jugo", "15", 0, 5, i);
        long c = id("insert into clientes(nombre,tipo,puntos,saldo_credito,limite_credito,total_gastado,fecha_registro,activo) " +
                "values ('C','VIP',3,0,100,0,now(),true) returning id");
        MvcResult noPoints = sale(p, 1, "EFECTIVO", "0", "0", c, null, true);
        assertThat(noPoints.getFlashMap().get("mensajeError").toString()).contains("puntos suficientes");
        assertThat(count("ventas")).isZero();
        amount("10", money("select stock_actual from insumo where id=?", i));
        for (String points : List.of("-4", "2147483647")) {
            mvc.perform(post("/clientes/" + c + "/puntos").with(admin()).with(csrf()).param("puntos", points))
                    .andExpect(redirectedUrl("/clientes"));
            assertThat(db.queryForObject("select puntos from clientes where id=?", Integer.class, c)).isEqualTo(3);
        }
        for (String amount : List.of("-1", "0", "100.001", "101")) {
            mvc.perform(post("/clientes/" + c + "/credito/consumir").with(admin()).with(csrf()).param("monto", amount))
                    .andExpect(redirectedUrl("/clientes"));
            amount("0", money("select saldo_credito from clientes where id=?", c));
        }
        mvc.perform(post("/clientes/" + c + "/credito/consumir").with(admin()).with(csrf()).param("monto", "30"))
                .andExpect(redirectedUrl("/clientes"));
        amount("30", money("select saldo_credito from clientes where id=?", c));
        mvc.perform(post("/clientes/" + c + "/credito/abonar").with(admin()).with(csrf()).param("abono", "31"))
                .andExpect(redirectedUrl("/clientes"));
        amount("30", money("select saldo_credito from clientes where id=?", c));
        mvc.perform(post("/clientes/" + c + "/credito/abonar").with(admin()).with(csrf()).param("abono", "20"))
                .andExpect(redirectedUrl("/clientes"));
        amount("10", money("select saldo_credito from clientes where id=?", c));
    }

    @Test
    void splitActualSonDosVentasYUnaMesaSeEnsuciaEnLaPrimera() throws Exception {
        long i = ingredient("Arroz", "20");
        long p = product("Bowl", "40", 0, 0, i);
        long mesa = id("insert into mesas(numero,capacidad,estado,activo) values (1,4,'OCUPADA',true) returning id");
        sale(p, 1, "EFECTIVO", "40", "0", null, mesa, false);
        assertThat(db.queryForObject("select estado from mesas where id=?", String.class, mesa)).isEqualTo("SUCIA");
        sale(p, 1, "TARJETA", "0", "40", null, mesa, false);
        assertThat(count("ventas")).isEqualTo(2);
        assertThat(count("venta_detalles")).isEqualTo(2);
        assertThat(db.queryForObject("select count(*) from ventas where mesa_id=?", Long.class, mesa)).isEqualTo(2);
        amount("16", money("select stock_actual from insumo where id=?", i));
    }

    @Test
    void puntosCanjeYCliente() throws Exception {
        long i = ingredient("Fruta", "30");
        long p = product("Jugo", "15", 3, 10, i);
        mvc.perform(post("/clientes/guardar").with(admin()).with(csrf())
                .param("nombre", "Cliente sintético").param("tipo", "VIP")
                .param("puntos", "20").param("limiteCredito", "100"))
                .andExpect(redirectedUrl("/clientes"));
        long c = id("select id from clientes where nombre='Cliente sintético'");
        sale(p, 1, "EFECTIVO", "15", "0", c, null, false);
        assertThat(db.queryForObject("select puntos from clientes where id=?", Integer.class, c)).isEqualTo(23);
        amount("15", money("select total_gastado from clientes where id=?", c));
        sale(p, 1, "EFECTIVO", "0", "0", c, null, true);
        assertThat(db.queryForObject("select puntos from clientes where id=?", Integer.class, c)).isEqualTo(13);
        amount("0", money("select total from ventas where id=2"));
        assertThat(db.queryForObject("select canjeado from venta_detalles where venta_id=2", Boolean.class)).isTrue();
        MvcResult missing = sale(p, 1, "EFECTIVO", "0", "0", null, null, true);
        assertThat(missing.getFlashMap().get("mensajeError").toString()).contains("cliente");
        assertThat(count("ventas")).isEqualTo(2);
        mvc.perform(post("/clientes/" + c + "/puntos").with(admin()).with(csrf()).param("puntos", "5"))
                .andExpect(redirectedUrl("/clientes"));
        assertThat(db.queryForObject("select puntos from clientes where id=?", Integer.class, c)).isEqualTo(18);
    }

    @Test
    void kdsAceptaEstadosArbitrariosHeredados() throws Exception {
        long i = ingredient("Hielo", "10");
        long p = product("Granizado", "20", 0, 0, i);
        sale(p, 1, "EFECTIVO", "20", "0", null, null, false);
        long detail = id("select id from venta_detalles");
        mvc.perform(post("/kds/actualizar-estado").with(admin()).with(csrf())
                .param("id", Long.toString(detail)).param("estado", "PREPARANDO"))
                .andExpect(redirectedUrl("/kds"));
        mvc.perform(get("/kds/api/datos").with(admin()))
                .andExpect(jsonPath("$.stats.preparando").value(1));
        mvc.perform(post("/kds/actualizar-estado").with(admin()).with(csrf())
                .param("id", Long.toString(detail)).param("estado", "CUALQUIERA"))
                .andExpect(redirectedUrl("/kds"));
        assertThat(db.queryForObject("select estado from venta_detalles", String.class)).isEqualTo("CUALQUIERA");
        mvc.perform(get("/kds/api/datos").with(admin()))
                .andExpect(jsonPath("$.stats.pendientes").value(0))
                .andExpect(jsonPath("$.stats.preparando").value(0));
    }

    @Test
    void mesasReservasConflictoYEstados() throws Exception {
        mvc.perform(post("/mesas/guardar").with(admin()).with(csrf())
                .param("numero", "7").param("capacidad", "4").param("zona", "Terraza"))
                .andExpect(redirectedUrl("/mesas"));
        long table = id("select id from mesas where numero=7");
        mvc.perform(post("/mesas/guardar").with(admin()).with(csrf())
                .param("numero", "7").param("capacidad", "4"))
                .andExpect(redirectedUrl("/mesas"));
        assertThat(count("mesas")).isEqualTo(1);
        String at = LocalDateTime.now().plusDays(2).withSecond(0).withNano(0).toString();
        mvc.perform(post("/reservas/guardar").with(admin()).with(csrf())
                .param("nombreCliente", "Invitado sintético").param("fechaHora", at)
                .param("numeroPersonas", "2").param("mesa.id", Long.toString(table)))
                .andExpect(redirectedUrl("/reservas"));
        assertThat(count("reservas")).isEqualTo(1);
        long booking = id("select id from reservas");
        mvc.perform(post("/reservas/guardar").with(admin()).with(csrf())
                .param("nombreCliente", "Otro invitado").param("fechaHora", at)
                .param("numeroPersonas", "2").param("mesa.id", Long.toString(table)))
                .andExpect(redirectedUrl("/reservas"));
        // Bug heredado: la búsqueda de conflictos ignora reservas PENDIENTE.
        assertThat(count("reservas")).isEqualTo(2);
        mvc.perform(post("/reservas/" + booking + "/estado").with(admin()).with(csrf())
                .param("estado", "CONFIRMADA")).andExpect(redirectedUrl("/reservas"));
        mvc.perform(post("/reservas/guardar").with(admin()).with(csrf())
                .param("nombreCliente", "Tercer invitado").param("fechaHora", at)
                .param("numeroPersonas", "2").param("mesa.id", Long.toString(table)))
                .andExpect(redirectedUrl("/reservas"));
        assertThat(count("reservas")).isEqualTo(2);
        mvc.perform(post("/reservas/" + booking + "/estado").with(admin()).with(csrf())
                .param("estado", "EN_CURSO")).andExpect(redirectedUrl("/reservas"));
        assertThat(db.queryForObject("select estado from mesas where id=?", String.class, table))
                .isEqualTo("OCUPADA");
        mvc.perform(get("/reservas/eventos").with(admin()))
                .andExpect(jsonPath("$[?(@.id == " + booking + ")].extendedProps.estado")
                        .value(org.hamcrest.Matchers.hasItem("EN_CURSO")));
    }

    @Test
    void cajaAperturaCierreDescuentaCambio() throws Exception {
        mvc.perform(post("/caja/abrir").with(admin()).with(csrf()).param("montoInicial", "-1"))
                .andExpect(redirectedUrl("/caja"));
        assertThat(count("corte_caja")).isZero();
        mvc.perform(post("/caja/abrir").with(admin()).with(csrf()).param("montoInicial", "100"))
                .andExpect(redirectedUrl("/caja"));
        mvc.perform(post("/caja/abrir").with(admin()).with(csrf()).param("montoInicial", "100"))
                .andExpect(redirectedUrl("/caja"));
        assertThat(count("corte_caja")).isEqualTo(1);
        long i = ingredient("Azúcar", "10");
        long p = product("Dulce", "20", 0, 0, i);
        sale(p, 1, "EFECTIVO", "25", "0", null, null, false);
        long cashbox = id("select id from corte_caja");
        mvc.perform(post("/caja/cerrar/" + cashbox).with(admin()).with(csrf())
                .param("montoContado", "-1")).andExpect(redirectedUrl("/caja"));
        assertThat(db.queryForObject("select estado from corte_caja", String.class)).isEqualTo("ABIERTO");
        mvc.perform(post("/caja/cerrar/" + cashbox).with(admin()).with(csrf())
                .param("montoContado", "120")).andExpect(redirectedUrl("/caja"));
        assertThat(db.queryForObject("select estado from corte_caja", String.class)).isEqualTo("CERRADO");
        amount("20", money("select total_efectivo from corte_caja"));
        amount("0", money("select diferencia from corte_caja"));
        mvc.perform(post("/caja/cerrar/" + cashbox).with(admin()).with(csrf())
                .param("montoContado", "999")).andExpect(redirectedUrl("/caja"));
        amount("120", money("select monto_contado from corte_caja"));
    }

    @Test
    void mermaValidaErroresYPronosticoBasico() throws Exception {
        long i = ingredient("Tomate", "20");
        long p = product("Ensalada", "30", 0, 0, i);
        sale(p, 1, "EFECTIVO", "30", "0", null, null, false);
        mvc.perform(post("/movimientos/merma/guardar").with(admin()).with(csrf())
                .param("insumo.id", Long.toString(i)).param("cantidad", "3")
                .param("comentario", "Caducidad sintética"))
                .andExpect(status().isOk());
        amount("15", money("select stock_actual from insumo where id=?", i));
        assertThat(db.queryForObject("select count(*) from movimiento_inventario where tipo_movimiento='MERMA'", Long.class))
                .isEqualTo(1);
        mvc.perform(post("/movimientos/merma/guardar").with(admin()).with(csrf())
                .param("insumo.id", Long.toString(i)).param("cantidad", "2"))
                .andExpect(status().isOk());
        assertThat(count("movimiento_inventario")).isEqualTo(2);
        mvc.perform(post("/movimientos/merma/guardar").with(admin()).with(csrf())
                .param("insumo.id", Long.toString(i)).param("cantidad", "100")
                .param("comentario", "Prueba de exceso"))
                .andExpect(status().isOk());
        amount("15", money("select stock_actual from insumo where id=?", i));
        mvc.perform(get("/ia/compras/api").with(admin())).andExpect(status().isOk())
                .andExpect(jsonPath("$.recomendaciones[0].nombreInsumo").value("Tomate"))
                .andExpect(jsonPath("$.estadisticas").exists());
    }
}
