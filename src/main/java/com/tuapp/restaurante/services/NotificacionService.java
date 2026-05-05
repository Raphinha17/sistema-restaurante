package com.tuapp.restaurante.services;

import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;
import org.springframework.http.ResponseEntity;
import java.util.HashMap;
import java.util.Map;

/**
 * Servicio para envío de notificaciones externas (WhatsApp / SMS)
 * En este ejemplo usamos UltraMsg (Gateway de WhatsApp muy común en México)
 */
@Service
public class NotificacionService {

    private final RestTemplate restTemplate;

    // Estos valores deberían ir en application.properties o en la base de datos
    private final String INSTANCE_ID = "YOUR_INSTANCE_ID"; 
    private final String TOKEN = "YOUR_TOKEN";
    private final String API_URL = "https://api.ultramsg.com/" + INSTANCE_ID + "/messages/chat";

    public NotificacionService() {
        this.restTemplate = new RestTemplate();
    }

    public void enviarAlertaWhatsApp(String telefonoDestino, String mensaje) {
        try {
            Map<String, String> body = new HashMap<>();
            body.put("token", TOKEN);
            body.put("to", telefonoDestino);
            body.put("body", mensaje);

            // En un entorno real, descomentar esta línea para enviar el mensaje
            // ResponseEntity<String> response = restTemplate.postForEntity(API_URL, body, String.class);
            
            System.out.println(">>> SIMULACIÓN WHATSAPP >>>");
            System.out.println("Para: " + telefonoDestino);
            System.out.println("Mensaje: " + mensaje);
        } catch (Exception e) {
            System.err.println("Error al enviar WhatsApp: " + e.getMessage());
        }
    }
}
