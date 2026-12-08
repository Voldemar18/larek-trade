package com.larek.trade.service;

import com.larek.trade.domain.Product;
import com.larek.trade.domain.ProductCategory;
import com.larek.trade.repository.ProductCategoryRepository;
import com.larek.trade.repository.ProductRepository;
import com.larek.trade.web.dto.CategoryDto;
import com.larek.trade.web.dto.ProductDto;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional(readOnly = true)
public class CatalogService {

    private final ProductRepository productRepository;
    private final ProductCategoryRepository categoryRepository;

    public CatalogService(ProductRepository productRepository, ProductCategoryRepository categoryRepository) {
        this.productRepository = productRepository;
        this.categoryRepository = categoryRepository;
    }

    public List<ProductDto> listProducts() {
        return productRepository.findByActiveTrueOrderByNameAsc().stream().map(this::toDto).toList();
    }

    public List<CategoryDto> listCategories() {
        return categoryRepository.findAll().stream()
                .sorted((a, b) -> a.getId().compareTo(b.getId()))
                .map(this::toDto)
                .toList();
    }

    public ProductDto toDto(Product p) {
        return new ProductDto(p.getId(), p.getSku(), p.getName(),
                p.getCategory().getCode(), p.getCategory().getName(), p.getUnit(),
                p.getPurchasePrice(), p.getRetailPrice(), p.getBaseDemand(), p.getPriceElasticity(), p.isActive());
    }

    public CategoryDto toDto(ProductCategory c) {
        return new CategoryDto(c.getId(), c.getCode(), c.getName(), c.getBaseDemand(), c.getIcon());
    }
}