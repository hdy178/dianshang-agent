package com.macro.mall.portal.service.impl;

import com.macro.mall.common.exception.ApiException;
import com.macro.mall.mapper.OmsCartItemMapper;
import com.macro.mall.model.OmsCartItem;
import com.macro.mall.portal.dao.PortalProductDao;
import com.macro.mall.portal.service.OmsPromotionService;
import com.macro.mall.portal.service.UmsMemberService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OmsCartItemServiceImplTest {
    @Mock OmsCartItemMapper cartItemMapper;
    @Mock PortalProductDao productDao;
    @Mock OmsPromotionService promotionService;
    @Mock UmsMemberService memberService;
    @InjectMocks OmsCartItemServiceImpl service;

    @Test
    void rejectsUnavailableCartProductsBeforePromotionCalculation() {
        OmsCartItem unavailable = new OmsCartItem();
        unavailable.setId(141L);
        unavailable.setProductId(1001L);
        when(cartItemMapper.selectByExample(any())).thenReturn(List.of(unavailable));
        when(productDao.getCartProduct(1001L)).thenReturn(null);

        assertThatThrownBy(() -> service.listPromotion(7L, List.of(141L)))
                .isInstanceOf(ApiException.class)
                .hasMessage("购物车中有已失效商品，请返回购物车删除后重试");
        verifyNoInteractions(promotionService);
    }
}
