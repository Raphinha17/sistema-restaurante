package com.tuapp.restaurante.controllers;

import com.tuapp.restaurante.models.Insumo;
import com.tuapp.restaurante.models.MovimientoInventario;
import com.tuapp.restaurante.repositories.InsumoRepository;
import com.tuapp.restaurante.repositories.MovimientoInventarioRepository;
import com.tuapp.restaurante.repositories.ProductoRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import java.util.List;

@Controller
@RequiredArgsConstructor
public class DashboardController {

    private final ProductoRepository productoRepository;
    private final InsumoRepository insumoRepository;
    private final MovimientoInventarioRepository movimientoRepository;

    @GetMapping("/dashboard")
    public String dashboard(Model model) {
        long totalProductos = productoRepository.count();
        List<Insumo> insumosCriticos = insumoRepository.findInsumosConStockCritico();
        List<MovimientoInventario> ultimosMovimientos = movimientoRepository.findTop10ByOrderByFechaDesc();

        model.addAttribute("totalProductos", totalProductos);
        model.addAttribute("insumosCriticos", insumosCriticos);
        model.addAttribute("ultimosMovimientos", ultimosMovimientos);

        return "dashboard";
    }
}
