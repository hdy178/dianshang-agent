package com.macro.mall.portal.agent;

import static org.assertj.core.api.Assertions.assertThat;

import com.macro.mall.model.PmsProduct;
import org.junit.jupiter.api.Test;

class PortalProductMapperTest {

    @Test
    void acceptsDatasetCatalogImages() {
        PmsProduct product = productWithImage("/local/catalog/amazon-2023/B077BNJHVJ.jpg");

        assertThat(PortalProductMapper.summary(product).imageUrl())
                .isEqualTo("/local/catalog/amazon-2023/B077BNJHVJ.jpg");
    }

    @Test
    void rejectsLocalPathTraversal() {
        PmsProduct product = productWithImage("/local/catalog/amazon-2023/../secret.jpg");

        assertThat(PortalProductMapper.summary(product).imageUrl()).isNull();
    }

    private PmsProduct productWithImage(String image) {
        PmsProduct product = new PmsProduct();
        product.setId(910000L);
        product.setName("Dataset product");
        product.setPic(image);
        product.setStock(10);
        return product;
    }
}
