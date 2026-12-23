package com.example.shop.repo;

import com.example.shop.model.Product;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public class JdbcProductRepository implements ProductRepository {

    private static final String FIND_BY_ID = "SELECT id, name FROM PRODUCT WHERE id = ?";

    @Override
    public Product findById(long id) {
        return query(FIND_BY_ID);
    }

    @Override
    public List<Product> findAll() {
        return List.of(query("SELECT p.id, p.name FROM PRODUCT p "
                + "JOIN CATEGORY c ON p.category_id = c.id"));
    }

    public void audit(long id) {
        run("INSERT INTO AUDIT_LOG (product_id) SELECT id FROM PRODUCT WHERE id = " + id);
    }

    private Product query(String sql) {
        return new Product.Builder().build();
    }

    private void run(String sql) {
    }
}
