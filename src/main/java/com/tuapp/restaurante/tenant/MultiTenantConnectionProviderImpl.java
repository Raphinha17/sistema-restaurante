package com.tuapp.restaurante.tenant;

import org.hibernate.engine.jdbc.connections.spi.AbstractMultiTenantConnectionProvider;
import org.hibernate.engine.jdbc.connections.spi.ConnectionProvider;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;

@Component
public class MultiTenantConnectionProviderImpl extends AbstractMultiTenantConnectionProvider {

    private final DataSource defaultDataSource;

    // Aquí podrías inyectar un servicio que cargue los DataSources desde una tabla
    // maestra
    // Por ahora usaremos un mapa simple para ilustrar el cambio de base de datos
    public MultiTenantConnectionProviderImpl(DataSource dataSource) {
        this.defaultDataSource = dataSource;
    }

    @Override
    protected ConnectionProvider getAnyConnectionProvider() {
        return new ConnectionProvider() {
            @Override
            public Connection getConnection() throws SQLException {
                return defaultDataSource.getConnection();
            }

            @Override
            public void closeConnection(Connection conn) throws SQLException {
                conn.close();
            }

            @Override
            public boolean supportsAggressiveRelease() {
                return false;
            }

            @Override
            public boolean isUnwrappableAs(Class unwrapType) {
                return false;
            }

            @Override
            public <T> T unwrap(Class<T> unwrapType) {
                return null;
            }
        };
    }

    @Override
    protected ConnectionProvider selectConnectionProvider(Object tenantIdentifier) {
        String tenantId = (String) tenantIdentifier;

        return new ConnectionProvider() {
            @Override
            public Connection getConnection() throws SQLException {
                Connection conn = defaultDataSource.getConnection();
                try (var stmt = conn.createStatement()) {
                    if (tenantId == null || tenantId.equals("public")) {
                        // Si no hay restaurante, buscamos solo en public
                        stmt.execute("SET search_path TO public");
                    } else {
                        // Si hay un restaurante, buscamos en su esquema Y LUEGO en public
                        // Esto permite que las tablas globales (como configuracion) se vean siempre
                        stmt.execute("SET search_path TO " + tenantId + ", public");
                    }
                } catch (SQLException e) {
                    // Fallback de seguridad
                    try (var stmt = conn.createStatement()) {
                        stmt.execute("SET search_path TO public");
                    }
                }
                return conn;
            }

            @Override
            public void closeConnection(Connection conn) throws SQLException {
                conn.close();
            }

            @Override
            public boolean supportsAggressiveRelease() {
                return false;
            }

            @Override
            public boolean isUnwrappableAs(Class unwrapType) {
                return false;
            }

            @Override
            public <T> T unwrap(Class<T> unwrapType) {
                return null;
            }
        };
    }
}