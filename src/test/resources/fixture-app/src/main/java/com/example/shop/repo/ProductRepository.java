package com.example.shop.repo;

import com.example.shop.model.Product;

import java.util.List;

public interface ProductRepository {
    Product findById(long id);

    List<Product> findAll();
}
