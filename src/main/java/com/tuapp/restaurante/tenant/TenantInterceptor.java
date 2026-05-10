package com.tuapp.restaurante.tenant;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * TenantInterceptor — Captura el identificador del restaurante.
 * 
 * Se puede extraer de:
 * 1. Subdominio (ej: piamonte.tuapp.com -> tenant = piamonte)
 * 2. Header (ej: X-Tenant-ID: piamonte)
 * 3. Parámetro de URL (ej: ?tenant=piamonte)
 */
@Component
public class TenantInterceptor implements HandlerInterceptor {

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        // Opción A: Por subdominio (ej: piamonte.restaurante.com)
        String serverName = request.getServerName();
        String tenantId = null;

        if (serverName.contains(".")) {
            tenantId = serverName.split("\\.")[0];
        }

        // Opción B: Por Header (Útil para pruebas o apps móviles)
        if (tenantId == null || tenantId.equals("localhost") || tenantId.equals("127")) {
            tenantId = request.getHeader("X-Tenant-ID");
        }

        // Si no se encuentra, usamos un valor por defecto o fallamos
        if (tenantId == null) {
            tenantId = "public"; // O podrías lanzar una excepción
        }

        TenantContext.setTenant(tenantId);
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) throws Exception {
        TenantContext.clear();
    }
}
