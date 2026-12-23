package com.example.shop.web;

import com.example.shop.model.Product;
import com.example.shop.service.CatalogService;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class CatalogController {

    private final CatalogService catalogService;

    public CatalogController(CatalogService catalogService) {
        this.catalogService = catalogService;
    }

    public String show(long id) {
        Product product = catalogService.getProduct(id);
        return product.getName();
    }

    public Object plugin(String name) throws Exception {
        return Class.forName(name).getDeclaredConstructor().newInstance();
    }
}
