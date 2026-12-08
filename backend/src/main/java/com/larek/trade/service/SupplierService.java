package com.larek.trade.service;

import com.larek.trade.domain.Supplier;
import com.larek.trade.domain.SupplierOffer;
import com.larek.trade.exception.ApiException;
import com.larek.trade.repository.SupplierOfferRepository;
import com.larek.trade.repository.SupplierRepository;
import com.larek.trade.web.dto.SupplierDto;
import com.larek.trade.web.dto.SupplierOfferDto;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

@Service
@Transactional(readOnly = true)
public class SupplierService {

    private final SupplierRepository supplierRepository;
    private final SupplierOfferRepository offerRepository;

    public SupplierService(SupplierRepository supplierRepository, SupplierOfferRepository offerRepository) {
        this.supplierRepository = supplierRepository;
        this.offerRepository = offerRepository;
    }

    public List<SupplierDto> listSuppliers() {
        return supplierRepository.findAllByOrderByIdAsc().stream().map(this::toDto).toList();
    }

    public Supplier requireSupplier(Long id) {
        return supplierRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("SUPPLIER_NOT_FOUND", "Поставщик не найден: " + id));
    }

    public List<SupplierOfferDto> offers(Long supplierId) {
        requireSupplier(supplierId);
        return offerRepository.findBySupplierIdAndAvailableTrueOrderByProductNameAsc(supplierId)
                .stream().map(this::toDto).toList();
    }

    public Optional<SupplierOffer> findOffer(Long supplierId, Long productId) {
        return offerRepository.findBySupplierIdAndProductId(supplierId, productId);
    }

    public SupplierOffer requireOffer(Long supplierId, Long productId) {
        return findOffer(supplierId, productId)
                .filter(SupplierOffer::isAvailable)
                .orElseThrow(() -> ApiException.badRequest("OFFER_NOT_FOUND",
                        "У поставщика нет доступного предложения по товару " + productId));
    }

    /**
     * Самый дешёвый поставщик для товара - используется автоматическими закупками.
     */
    public Optional<SupplierOffer> cheapestOffer(Long productId) {
        return offerRepository.findAvailableForProducts(List.of(productId)).stream()
                .min(Comparator.comparing(SupplierOffer::getUnitPrice));
    }

    private SupplierDto toDto(Supplier s) {
        int offers = offerRepository.findBySupplierIdAndAvailableTrueOrderByProductNameAsc(s.getId()).size();
        return new SupplierDto(s.getId(), s.getCode(), s.getName(), s.getDescription(),
                s.getDistrict() != null ? s.getDistrict().getCode() : null,
                s.getDeliveryFee(), s.getMinOrderValue(), s.getLeadTimeHours(), s.getReliability(), offers);
    }

    private SupplierOfferDto toDto(SupplierOffer o) {
        BigDecimal retail = o.getProduct().getRetailPrice();
        BigDecimal margin = o.getUnitPrice().signum() == 0 ? BigDecimal.ZERO
                : retail.subtract(o.getUnitPrice())
                .divide(o.getUnitPrice(), 4, RoundingMode.HALF_UP)
                .multiply(BigDecimal.valueOf(100))
                .setScale(1, RoundingMode.HALF_UP);
        return new SupplierOfferDto(o.getProduct().getId(), o.getProduct().getSku(), o.getProduct().getName(),
                o.getProduct().getCategory().getCode(), o.getProduct().getUnit(),
                o.getUnitPrice(), o.getMinQuantity(), retail, margin);
    }
}