package com.macro.mall.portal.marketplace;

import static com.macro.mall.portal.marketplace.MarketplaceModels.*;

import com.macro.mall.common.api.CommonResult;
import com.macro.mall.portal.merchant.MerchantAuthorization;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/marketplace/governance")
public class MarketplaceGovernanceController {
    private final MarketplaceGovernanceService service;
    private final MerchantAuthorization authorization;

    public MarketplaceGovernanceController(MarketplaceGovernanceService service, MerchantAuthorization authorization) {
        this.service = service;
        this.authorization = authorization;
    }

    @PostMapping("/shops/{shopId}/submit")
    public CommonResult<GovernanceStatusView> submitShop(@PathVariable long shopId) {
        return CommonResult.success(service.submitShopForReview(shopId));
    }

    @PostMapping("/shops/{shopId}/products/{productId}/submit")
    public CommonResult<GovernanceStatusView> submitProduct(@PathVariable long shopId, @PathVariable long productId) {
        return CommonResult.success(service.submitProductForReview(shopId, productId));
    }

    /** Operator identity is authenticated by the gateway; deployment maps this route to the operator role. */
    @PostMapping("/operations/shops/{shopId}/review")
    @ResponseStatus(HttpStatus.OK)
    public CommonResult<GovernanceStatusView> reviewShop(@PathVariable long shopId, @Valid @RequestBody ReviewDecisionRequest request) {
        return CommonResult.success(service.reviewShop(shopId, request.decision(), request.note(), authorization.currentMemberId()));
    }

    @PostMapping("/operations/products/{productId}/review")
    public CommonResult<GovernanceStatusView> reviewProduct(@PathVariable long productId, @Valid @RequestBody ReviewDecisionRequest request) {
        return CommonResult.success(service.reviewProduct(productId, request.decision(), request.note(), authorization.currentMemberId()));
    }
}
