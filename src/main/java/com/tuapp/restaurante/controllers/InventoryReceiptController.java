package com.tuapp.restaurante.controllers;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.tuapp.restaurante.inventory.*;
import com.tuapp.restaurante.models.InventoryPurchasePresentation;
import com.tuapp.restaurante.repositories.UsuarioRepository;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import java.util.*;
import static com.tuapp.restaurante.inventory.InventoryPermissionService.Permission.*;

@Controller
public class InventoryReceiptController {
    private final ReceiptService receipts;
    private final PurchasePresentationService presentations;
    private final ReceiptQueryService queries;
    private final InventoryPermissionService permissions;
    private final UsuarioRepository users;
    private final ObjectMapper json;
    public InventoryReceiptController(ReceiptService receipts, PurchasePresentationService presentations,
            ReceiptQueryService queries, InventoryPermissionService permissions, UsuarioRepository users, ObjectMapper json) {
        this.receipts=receipts; this.presentations=presentations; this.queries=queries;
        this.permissions=permissions; this.users=users; this.json=json;
    }
    private Long actor(Authentication auth) {
        if (auth==null) throw new AccessDeniedException("Inicia sesión");
        return users.findByUsername(auth.getName()).filter(u -> u.isActivo())
                .orElseThrow(() -> new AccessDeniedException("Usuario inactivo")).getId();
    }
    @GetMapping("/inventario/recepciones/nueva")
    public String newReceipt(Authentication auth,Model model) {
        Long actor=actor(auth);
        permissions.require(actor,INVENTARIO_RECIBIR);
        model.addAttribute("titulo","Nueva recepción");
        model.addAttribute("currency",queries.currency());
        model.addAttribute("ingredients",queries.ingredients(actor));
        model.addAttribute("suppliers",queries.suppliers(actor));
        model.addAttribute("canManage",permissions.allowed(actor,INVENTARIO_GESTIONAR_PRESENTACIONES));
        model.addAttribute("actorContext",actor);
        return "inventario/recepciones/nueva";
    }
    public record Capture(UUID requestId,String currency,Long supplierId,String externalDocument,List<ReceiptService.Line> lines) {}
    @PostMapping("/inventario/recepciones")
    @ResponseBody
    public Map<String,Object> confirm(Authentication auth,@RequestBody JsonNode body) throws JsonProcessingException {
        Long actor=actor(auth);
        permissions.require(actor,INVENTARIO_RECIBIR);
        var c=parse(body,Capture.class);
        var result=receipts.confirm(new ReceiptService.Command(c.requestId(),actor,c.currency(),c.supplierId(),c.externalDocument(),c.lines()));
        // La llamada vuelve después del commit del proxy transaccional.
        return Map.of("estado","CONFIRMADA","receiptId",result.receiptId(),"requestId",result.requestId(),
                "detailUrl","/inventario/recepciones/"+result.receiptId());
    }
    @GetMapping("/inventario/recepciones")
    public String history(Authentication auth,@RequestParam(defaultValue="0") int page,
                          @RequestParam(required=false) UUID requestId,Model model) {
        model.addAttribute("titulo","Historial de recepciones");
        model.addAttribute("receipts",queries.history(actor(auth),page,requestId));
        model.addAttribute("requestId",requestId);
        return "inventario/recepciones/historial";
    }
    @GetMapping("/inventario/recepciones/{id}")
    public String detail(Authentication auth,@PathVariable Long id,Model model) {
        model.addAttribute("titulo","Detalle de recepción");
        model.addAttribute("detail",queries.detail(actor(auth),id));
        return "inventario/recepciones/detalle";
    }
    @GetMapping(value="/insumos/{insumoId}/presentaciones",params="captura=true")
    @ResponseBody
    public List<PurchasePresentationService.View> capturePresentations(Authentication auth,@PathVariable Long insumoId) {
        return presentations.list(actor(auth),insumoId,true);
    }
    @GetMapping(value="/insumos/{insumoId}/presentaciones",params="!captura")
    public String catalog(Authentication auth,@PathVariable Long insumoId,Model model) {
        Long actor=actor(auth);
        model.addAttribute("titulo","Presentaciones de compra");
        model.addAttribute("ingredient",queries.ingredient(actor,insumoId));
        model.addAttribute("presentations",presentations.list(actor,insumoId,false));
        return "inventario/recepciones/presentaciones";
    }
    @PostMapping("/insumos/{insumoId}/presentaciones")
    @ResponseBody
    public PurchasePresentationService.View create(Authentication auth,@PathVariable Long insumoId,
                                                  @RequestBody JsonNode body) throws JsonProcessingException {
        Long actor=actor(auth); permissions.require(actor,INVENTARIO_GESTIONAR_PRESENTACIONES);
        return presentations.create(actor,insumoId,parse(body,PurchasePresentationService.Create.class));
    }
    public record Rename(String nombre) {}
    public record State(InventoryPurchasePresentation.Status estado) {}
    @PostMapping("/insumos/{insumoId}/presentaciones/{id}/nombre")
    @ResponseBody
    public PurchasePresentationService.View rename(Authentication auth,@PathVariable Long insumoId,@PathVariable Long id,
                                                   @RequestBody JsonNode body) throws JsonProcessingException {
        Long actor=actor(auth); permissions.require(actor,INVENTARIO_GESTIONAR_PRESENTACIONES);
        return presentations.rename(actor,insumoId,id,parse(body,Rename.class).nombre());
    }
    @PostMapping("/insumos/{insumoId}/presentaciones/{id}/estado")
    @ResponseBody
    public PurchasePresentationService.View state(Authentication auth,@PathVariable Long insumoId,@PathVariable Long id,
                                                  @RequestBody JsonNode body) throws JsonProcessingException {
        Long actor=actor(auth); permissions.require(actor,INVENTARIO_GESTIONAR_PRESENTACIONES);
        return presentations.status(actor,insumoId,id,parse(body,State.class).estado());
    }
    private <T> T parse(JsonNode body,Class<T> type) throws JsonProcessingException {
        if (body==null || !body.isObject()) throw new IllegalArgumentException("Se requiere un objeto de captura");
        return json.readerFor(type).with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).readValue(body.toString());
    }
    @ExceptionHandler(ReceiptException.class)
    @ResponseBody
    public ResponseEntity<?> receiptError(ReceiptException ex) {
        int status=ex.kind()==ReceiptException.Kind.MONEDA_NO_CONFIGURADA?503:409;
        return error(status,ex.kind().name(),ex.getMessage(),true);
    }
    @ExceptionHandler(AccessDeniedException.class)
    @ResponseBody
    public ResponseEntity<?> denied(AccessDeniedException ex) {
        return error(403,"SIN_PERMISO","No tienes permiso para esta operación.",true);
    }
    @ExceptionHandler({JsonProcessingException.class,HttpMessageNotReadableException.class,MethodArgumentTypeMismatchException.class})
    @ResponseBody
    public ResponseEntity<?> binding(Exception ex) {
        return error(400,"CAPTURA_INVALIDA","Revisa el formato y los campos de la captura; no se admiten cambios de regla ni actor.",true);
    }
    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseBody
    public ResponseEntity<?> validation(IllegalArgumentException ex) {
        return error(422,"VALIDACION",ex.getMessage(),true);
    }
    @ExceptionHandler(Exception.class)
    @ResponseBody
    public ResponseEntity<?> technical(Exception ex) {
        org.slf4j.LoggerFactory.getLogger(InventoryReceiptController.class).error("Fallo técnico en recepción/catálogo",ex);
        return error(500,"RESULTADO_DESCONOCIDO","No se pudo confirmar el resultado. Consulta el historial o reintenta el mismo envío.",false);
    }
    private ResponseEntity<?> error(int status,String code,String message,boolean noEffects) {
        return ResponseEntity.status(status).body(Map.of("codigo",code,"mensaje",message,"sinEfectos",noEffects));
    }
}
