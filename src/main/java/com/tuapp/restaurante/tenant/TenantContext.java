package com.tuapp.restaurante.tenant;

/**
 * TenantContext — almacena el identificador del restaurante activo
 * por cada hilo de solicitud (ThreadLocal).
 */
public final class TenantContext {

    private static final ThreadLocal<String> CURRENT_TENANT = new ThreadLocal<>();

    private TenantContext() {}

    public static String getTenant() {
        return CURRENT_TENANT.get();
    }

    public static void setTenant(String tenantId) {
        CURRENT_TENANT.set(tenantId);
    }

    public static void clear() {
        CURRENT_TENANT.remove();
    }
}
