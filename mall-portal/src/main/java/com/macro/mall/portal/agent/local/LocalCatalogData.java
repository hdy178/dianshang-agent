package com.macro.mall.portal.agent.local;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

final class LocalCatalogData {

    static final List<LocalProduct> PRODUCTS = List.of(
            product(1001, 10011, 101, 7, "ThinkBook 14+ 2026", "笔记本", 6899, "32G", "1T", 12),
            product(1002, 10021, 102, 7, "MateBook 14 Pro", "笔记本", 7199, "32G", "1T", 8),
            product(1003, 10031, 103, 7, "ROG 幻14 Air", "笔记本", 7499, "32G", "1T", 5),
            product(1004, 10041, 101, 7, "ThinkPad X1 Carbon", "笔记本", 9999, "32G", "1T", 3),
            product(2001, 20011, 104, 8, "Mall Phone Pro", "手机", 4299, "16G", "512G", 20),
            product(2002, 20021, 104, 8, "Mall Phone Air", "手机", 2999, "12G", "256G", 0),
            product(2003, 20031, 104, 8, "Mall Phone Max", "手机", 5299, "16G", "1T", 9),
            product(2004, 20041, 104, 8, "Mall Phone Mini", "手机", 2499, "8G", "256G", 14),
            product(3001, 30011, 105, 9, "Ergo Chair A", "办公椅", 1699, "网布", "黑色", 18),
            product(3002, 30021, 105, 9, "Ergo Chair Pro", "办公椅", 2699, "网布", "灰色", 7),
            product(3003, 30031, 105, 9, "Ergo Chair Lite", "办公椅", 999, "织物", "黑色", 0),
            product(3004, 30041, 105, 9, "Ergo Chair Executive", "办公椅", 3999, "真皮", "棕色", 4)
    );

    private static LocalProduct product(long productId, long skuId, long brandId,
                                        long categoryId, String name, String category,
                                        long price, String firstAttribute,
                                        String secondAttribute, int stock) {
        boolean chair = categoryId == 9;
        Map<String, String> attributes = chair
                ? Map.of("材质", firstAttribute, "颜色", secondAttribute)
                : Map.of("内存", firstAttribute, "存储", secondAttribute);
        return new LocalProduct(productId, skuId, brandId, categoryId, name, category,
                BigDecimal.valueOf(price), attributes, stock);
    }

    record LocalProduct(long productId, long skuId, long brandId, long categoryId,
                        String name, String category, BigDecimal price,
                        Map<String, String> attributes, int stock) {
        LocalProduct {
            attributes = Map.copyOf(attributes);
        }
    }

    private LocalCatalogData() {
    }
}
