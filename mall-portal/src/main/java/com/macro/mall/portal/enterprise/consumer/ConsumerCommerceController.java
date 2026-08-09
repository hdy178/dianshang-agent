package com.macro.mall.portal.enterprise.consumer;

import com.macro.mall.common.api.CommonResult;
import com.macro.mall.portal.enterprise.consumer.ConsumerCommerceModels.AddCartRequest;
import com.macro.mall.portal.enterprise.consumer.ConsumerCommerceModels.CheckoutRequest;
import com.macro.mall.portal.enterprise.consumer.ConsumerCommerceModels.ReturnRequest;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/enterprise/commerce")
public class ConsumerCommerceController {
    private final ConsumerCommerceService commerce;

    public ConsumerCommerceController(ConsumerCommerceService commerce) {
        this.commerce = commerce;
    }

    @PostMapping("/cart/items")
    public CommonResult<?> addToCart(@RequestBody AddCartRequest request) {
        return CommonResult.success(commerce.addToCart(request));
    }

    @PostMapping("/checkouts")
    public CommonResult<?> prepareCheckout(@RequestBody CheckoutRequest request) {
        return CommonResult.success(commerce.prepareCheckout(request));
    }

    @PostMapping("/checkouts/{checkoutId}/orders")
    public CommonResult<?> createOrders(@PathVariable long checkoutId,
                                        @RequestHeader("Idempotency-Key") String idempotencyKey) {
        return CommonResult.success(commerce.createOrders(checkoutId, idempotencyKey));
    }

    @PostMapping("/checkouts/{checkoutId}/sandbox-payment")
    public CommonResult<?> pay(@PathVariable long checkoutId,
                               @RequestHeader("Idempotency-Key") String idempotencyKey) {
        return CommonResult.success(commerce.pay(checkoutId, idempotencyKey));
    }

    @PostMapping("/orders/{orderId}/receipt")
    public CommonResult<?> confirmReceipt(@PathVariable long orderId,
                                          @RequestHeader("Idempotency-Key") String idempotencyKey) {
        return CommonResult.success(commerce.confirmReceipt(orderId, idempotencyKey));
    }

    @PostMapping("/returns")
    public CommonResult<?> requestReturn(@RequestBody ReturnRequest request) {
        return CommonResult.success(commerce.requestReturn(request));
    }
}
