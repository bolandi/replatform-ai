package com.example.shop.service;

import com.example.shop.model.Order;
import com.example.shop.repo.OrderMapper;
import org.springframework.beans.factory.annotation.Autowired;

public class OrderService {

    @Autowired
    private OrderMapper orderMapper;

    public Order load(long id) {
        return orderMapper.getOrder(id);
    }
}
