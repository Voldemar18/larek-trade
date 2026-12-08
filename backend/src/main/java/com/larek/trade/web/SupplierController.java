package com.larek.trade.web;

import com.larek.trade.service.SupplierService;
import com.larek.trade.web.dto.SupplierDto;
import com.larek.trade.web.dto.SupplierOfferDto;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/suppliers")
@Tag(name = "Поставщики", description = "Список поставщиков и их каталог")
public class SupplierController {

    private final SupplierService supplierService;

    public SupplierController(SupplierService supplierService) {
        this.supplierService = supplierService;
    }

    @GetMapping
    @Operation(summary = "Все поставщики")
    public List<SupplierDto> list() {
        return supplierService.listSuppliers();
    }

    @GetMapping("/{supplierId}/offers")
    @Operation(summary = "Каталог поставщика")
    public List<SupplierOfferDto> offers(@PathVariable Long supplierId) {
        return supplierService.offers(supplierId);
    }
}