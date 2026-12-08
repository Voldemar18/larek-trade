package com.larek.trade.web;

import com.larek.trade.service.CatalogService;
import com.larek.trade.web.dto.CategoryDto;
import com.larek.trade.web.dto.ProductDto;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/catalog")
@Tag(name = "Каталог", description = "Товары и категории")
public class CatalogController {

    private final CatalogService catalogService;

    public CatalogController(CatalogService catalogService) {
        this.catalogService = catalogService;
    }

    @GetMapping("/products")
    @Operation(summary = "Список активных товаров")
    public List<ProductDto> products() {
        return catalogService.listProducts();
    }

    @GetMapping("/categories")
    @Operation(summary = "Категории товаров")
    public List<CategoryDto> categories() {
        return catalogService.listCategories();
    }
}