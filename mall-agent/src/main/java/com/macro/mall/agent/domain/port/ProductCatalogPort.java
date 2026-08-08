package com.macro.mall.agent.domain.port;

import com.macro.mall.agent.domain.model.ProductModels.ProductDetails;
import com.macro.mall.agent.domain.model.ProductModels.ProductSearchCriteria;
import com.macro.mall.agent.domain.model.ProductModels.ProductSummary;
import java.util.List;

public interface ProductCatalogPort {

    List<ProductSummary> search(ProductSearchCriteria criteria);

    List<ProductDetails> details(List<Long> productIds);
}
