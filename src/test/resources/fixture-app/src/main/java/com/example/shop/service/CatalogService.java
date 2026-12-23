package com.example.shop.service;

import com.example.shop.model.Product;
import com.example.shop.repo.ProductRepository;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class CatalogService {

    private final ProductRepository productRepository;

    public CatalogService(ProductRepository productRepository) {
        this.productRepository = productRepository;
    }

    public Product getProduct(long id) {
        return productRepository.findById(id);
    }

    public Product getProductOrFirst(long id) {
        Product p = productRepository.findById(id);
        return p != null ? p : productRepository.findAll().get(0);
    }
}
