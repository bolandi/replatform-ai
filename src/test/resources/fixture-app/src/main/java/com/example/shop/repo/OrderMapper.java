package com.example.shop.repo;

import com.example.shop.model.Order;

public interface OrderMapper {
    Order getOrder(long id);

    void insertOrder(Order order);
}
