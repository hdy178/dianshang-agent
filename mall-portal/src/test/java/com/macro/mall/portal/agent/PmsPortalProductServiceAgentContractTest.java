package com.macro.mall.portal.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.macro.mall.mapper.PmsBrandMapper;
import com.macro.mall.mapper.PmsProductAttributeMapper;
import com.macro.mall.mapper.PmsProductMapper;
import com.macro.mall.mapper.PmsSkuStockMapper;
import com.macro.mall.model.PmsProduct;
import com.macro.mall.portal.dao.PortalProductDao;
import com.macro.mall.portal.service.impl.PmsPortalProductServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class PmsPortalProductServiceAgentContractTest {

    @Mock
    private PmsProductMapper productMapper;

    @Mock
    private PmsBrandMapper brandMapper;

    @Mock
    private PmsProductAttributeMapper productAttributeMapper;

    @Mock
    private PmsSkuStockMapper skuStockMapper;

    @Mock
    private PortalProductDao portalProductDao;

    private PmsPortalProductServiceImpl products;

    @BeforeEach
    void setUp() {
        products = new PmsPortalProductServiceImpl();
        ReflectionTestUtils.setField(products, "productMapper", productMapper);
        ReflectionTestUtils.setField(products, "brandMapper", brandMapper);
        ReflectionTestUtils.setField(products, "productAttributeMapper", productAttributeMapper);
        ReflectionTestUtils.setField(products, "skuStockMapper", skuStockMapper);
        ReflectionTestUtils.setField(products, "portalProductDao", portalProductDao);
    }

    @Test
    void missingPrimaryKeyReturnsNullBeforeDereferencingProduct() {
        when(productMapper.selectByPrimaryKey(404L)).thenReturn(null);

        assertThat(products.detail(404L)).isNull();
        verifyNoInteractions(brandMapper);
    }

    @Test
    void internalNullDereferenceStillPropagates() {
        PmsProduct product = new PmsProduct();
        product.setId(10L);
        product.setBrandId(2L);
        when(productMapper.selectByPrimaryKey(10L)).thenReturn(product);
        NullPointerException failure = new NullPointerException("internal mapper failure");
        when(brandMapper.selectByPrimaryKey(2L)).thenThrow(failure);

        assertThatThrownBy(() -> products.detail(10L)).isSameAs(failure);
    }

    @Test
    void detailTreatsAnUnsetAttributeCategoryAsAnEmptyAttributeSet() {
        PmsProduct product = new PmsProduct();
        product.setId(910006L);
        product.setBrandId(900001L);
        product.setPromotionType(1);
        when(productMapper.selectByPrimaryKey(910006L)).thenReturn(product);

        var detail = products.detail(910006L);

        assertThat(detail.getProductAttributeList()).isEmpty();
        assertThat(detail.getProductAttributeValueList()).isEmpty();
        verifyNoInteractions(productAttributeMapper);
    }
}
