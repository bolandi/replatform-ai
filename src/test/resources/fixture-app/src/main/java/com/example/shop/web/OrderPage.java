package com.example.shop.web;

import com.example.shop.model.Limits;
import com.example.shop.service.OrderService;

/** Reaches Order and Product only through return types and a lambda, never by name. */
public class OrderPage {
    private final OrderService orderService = new OrderService();

    public String names(long id) {
        StringBuilder text = new StringBuilder();
        orderService.load(id).products().forEach(p -> text.append(p.getName()));
        return text.length() > Limits.MAX_ITEMS ? text.substring(0, Limits.MAX_ITEMS) : text.toString();
    }
}
