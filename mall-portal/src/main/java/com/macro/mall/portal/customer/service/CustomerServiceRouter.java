package com.macro.mall.portal.customer.service;

import javax.sql.DataSource;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
public class CustomerServiceRouter {

    public sealed interface RoutingQuestion permits ProductQuestion, OrderQuestion, ShopQuestion {
        long sourceId();
    }

    public record ProductQuestion(long sourceId) implements RoutingQuestion {
    }

    public record OrderQuestion(long sourceId) implements RoutingQuestion {
    }

    public record ShopQuestion(long sourceId) implements RoutingQuestion {
    }

    private final NamedParameterJdbcTemplate jdbc;

    public CustomerServiceRouter(DataSource dataSource) {
        this.jdbc = new NamedParameterJdbcTemplate(dataSource);
    }

    public long route(RoutingQuestion question) {
        try {
            if (question instanceof ProductQuestion) {
                return jdbc.queryForObject(
                        "SELECT shop_id FROM mms_product_ownership WHERE product_id=:sourceId",
                        java.util.Map.of("sourceId", question.sourceId()),
                        Long.class);
            }
            if (question instanceof OrderQuestion) {
                return jdbc.queryForObject(
                        "SELECT shop_id FROM mms_order_shop WHERE order_id=:sourceId",
                        java.util.Map.of("sourceId", question.sourceId()),
                        Long.class);
            }
            if (question instanceof ShopQuestion) {
                return jdbc.queryForObject(
                        "SELECT id FROM mms_shop WHERE id=:sourceId AND status='ACTIVE'",
                        java.util.Map.of("sourceId", question.sourceId()),
                        Long.class);
            }
        } catch (EmptyResultDataAccessException exception) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "CUSTOMER_SERVICE_ROUTE_NOT_FOUND", exception);
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "CUSTOMER_SERVICE_SOURCE_INVALID");
    }
}
