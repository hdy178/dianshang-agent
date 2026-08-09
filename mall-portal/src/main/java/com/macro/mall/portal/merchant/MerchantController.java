package com.macro.mall.portal.merchant;

import static com.macro.mall.portal.merchant.MerchantModels.*;

import com.macro.mall.common.api.CommonResult;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/merchant")
public class MerchantController {

    private final MerchantService service;

    public MerchantController(MerchantService service) {
        this.service = service;
    }

    @PostMapping("/applications")
    @ResponseStatus(HttpStatus.CREATED)
    public CommonResult<ApplicationView> submitApplication(@Valid @RequestBody ApplicationRequest request) {
        return CommonResult.success(service.submitApplication(request));
    }

    @GetMapping("/applications/mine")
    public CommonResult<List<ApplicationView>> applications() {
        return CommonResult.success(service.applications());
    }

    @GetMapping("/shops")
    public CommonResult<List<ShopView>> shops() {
        return CommonResult.success(service.shops());
    }

    @GetMapping("/shops/{shopId}/staff")
    public CommonResult<List<StaffView>> staff(@PathVariable long shopId) {
        return CommonResult.success(service.staff(shopId));
    }

    @PostMapping("/shops/{shopId}/staff")
    @ResponseStatus(HttpStatus.CREATED)
    public CommonResult<StaffView> addStaff(
            @PathVariable long shopId,
            @Valid @RequestBody StaffRequest request) {
        return CommonResult.success(service.addStaff(shopId, request));
    }

    @GetMapping("/shops/{shopId}/products")
    public CommonResult<List<ProductView>> products(@PathVariable long shopId) {
        return CommonResult.success(service.products(shopId));
    }

    @PostMapping("/shops/{shopId}/products")
    @ResponseStatus(HttpStatus.CREATED)
    public CommonResult<ProductView> createProduct(
            @PathVariable long shopId,
            @Valid @RequestBody ProductCreateRequest request) {
        return CommonResult.success(service.createProduct(shopId, request));
    }

    @PutMapping("/shops/{shopId}/products/{productId}/publication")
    public CommonResult<ProductView> updatePublication(
            @PathVariable long shopId,
            @PathVariable long productId,
            @Valid @RequestBody PublicationRequest request) {
        return CommonResult.success(service.updatePublication(shopId, productId, request));
    }

    @PutMapping("/shops/{shopId}/inventory/{skuId}")
    public CommonResult<InventoryAdjustmentView> adjustInventory(
            @PathVariable long shopId,
            @PathVariable long skuId,
            @Valid @RequestBody InventoryAdjustmentRequest request) {
        return CommonResult.success(service.adjustInventory(shopId, skuId, request));
    }

    @GetMapping("/shops/{shopId}/orders")
    public CommonResult<List<OrderView>> orders(@PathVariable long shopId) {
        return CommonResult.success(service.orders(shopId));
    }

    @PutMapping("/shops/{shopId}/orders/{orderId}/status")
    public CommonResult<OrderView> updateOrderStatus(
            @PathVariable long shopId,
            @PathVariable long orderId,
            @Valid @RequestBody OrderStatusRequest request) {
        return CommonResult.success(service.updateOrderStatus(shopId, orderId, request));
    }

    @GetMapping("/shops/{shopId}/statements")
    public CommonResult<List<StatementView>> statements(@PathVariable long shopId) {
        return CommonResult.success(service.statements(shopId));
    }
}
