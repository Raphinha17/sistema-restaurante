package com.tuapp.restaurante.models;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;

@Entity
@Table(name = "configuracion_sistema")
public class ConfiguracionSistema {

    @Id
    private Long id = 1L;

    private String nombreNegocio = "RestaurantePRO";
    private String slogan = "Sistema de Gestión";
    private String telefono;
    private String email;

    @Column(length = 500)
    private String direccion;

    private String rfc;
    private String moneda = "MXN";
    private String simboloMoneda = "$";

    @Column(precision = 5, scale = 2)
    private BigDecimal porcentajeIva = BigDecimal.ZERO;

    private Boolean ivaIncluido = false;
    private Boolean permitirDescuentos = true;
    private String monedaFecha = "es-MX";
    private String zonaHoraria = "America/Mexico_City";

    @Column(length = 1000)
    private String mensajeTicket = "¡Gracias por su preferencia!";

    public ConfiguracionSistema() {}

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getNombreNegocio() { return nombreNegocio; }
    public void setNombreNegocio(String nombreNegocio) { this.nombreNegocio = nombreNegocio; }

    public String getSlogan() { return slogan; }
    public void setSlogan(String slogan) { this.slogan = slogan; }

    public String getTelefono() { return telefono; }
    public void setTelefono(String telefono) { this.telefono = telefono; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public String getDireccion() { return direccion; }
    public void setDireccion(String direccion) { this.direccion = direccion; }

    public String getRfc() { return rfc; }
    public void setRfc(String rfc) { this.rfc = rfc; }

    public String getMoneda() { return moneda; }
    public void setMoneda(String moneda) { this.moneda = moneda; }

    public String getSimboloMoneda() { return simboloMoneda; }
    public void setSimboloMoneda(String simboloMoneda) { this.simboloMoneda = simboloMoneda; }

    public BigDecimal getPorcentajeIva() { return porcentajeIva; }
    public void setPorcentajeIva(BigDecimal porcentajeIva) { this.porcentajeIva = porcentajeIva; }

    public Boolean getIvaIncluido() { return ivaIncluido; }
    public void setIvaIncluido(Boolean ivaIncluido) { this.ivaIncluido = ivaIncluido; }

    public Boolean getPermitirDescuentos() { return permitirDescuentos; }
    public void setPermitirDescuentos(Boolean permitirDescuentos) { this.permitirDescuentos = permitirDescuentos; }

    public String getMonedaFecha() { return monedaFecha; }
    public void setMonedaFecha(String monedaFecha) { this.monedaFecha = monedaFecha; }

    public String getZonaHoraria() { return zonaHoraria; }
    public void setZonaHoraria(String zonaHoraria) { this.zonaHoraria = zonaHoraria; }

    public String getMensajeTicket() { return mensajeTicket; }
    public void setMensajeTicket(String mensajeTicket) { this.mensajeTicket = mensajeTicket; }
}
