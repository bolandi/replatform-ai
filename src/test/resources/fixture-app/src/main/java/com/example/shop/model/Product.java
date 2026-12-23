package com.example.shop.model;

import javax.persistence.Entity;
import javax.persistence.Table;

@Entity
@Table(name = "PRODUCT")
public class Product extends BaseEntity {
    private String name;

    public String getName() {
        return name;
    }

    /** Nested type: folded into Product in the map. */
    public static class Builder {
        public Product build() {
            return new Product();
        }
    }
}
