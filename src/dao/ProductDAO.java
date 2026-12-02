package dao;

import model.Product;
import util.DBConnection;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public class ProductDAO {

    public boolean insertProduct(Product p) {
        String sql = "INSERT INTO products (sku, name, category, price, current_stock, min_stock, max_stock, supplier_id) VALUES (?, ?, ?, ?, ?, ?, ?, ?)";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {

            stmt.setString(1, p.getSku());
            stmt.setString(2, p.getName());
            stmt.setString(3, p.getCategory());
            stmt.setDouble(4, p.getPrice());
            stmt.setInt(5, p.getCurrentStock());
            stmt.setInt(6, p.getMinStock());
            stmt.setInt(7, p.getMaxStock() > 0 ? p.getMaxStock() : 100);
            stmt.setInt(8, p.getSupplierId() > 0 ? p.getSupplierId() : 1);

            return stmt.executeUpdate() > 0;
        } catch (SQLException e) {
            e.printStackTrace();
            return false;
        }
    }

    public Product getProductById(int id) {
        String sql = "SELECT * FROM products WHERE product_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {

            stmt.setInt(1, id);
            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    return mapResultSetToProduct(rs);
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return null;
    }

    public List<Product> getAllProducts() {
        List<Product> products = new ArrayList<>();
        String sql = "SELECT * FROM products";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql);
             ResultSet rs = stmt.executeQuery()) {

            while (rs.next()) {
                products.add(mapResultSetToProduct(rs));
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return products;
    }

    public boolean updateStock(int productId, int newStock) {
        String sql = "UPDATE products SET current_stock = ? WHERE product_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {

            stmt.setInt(1, newStock);
            stmt.setInt(2, productId);

            return stmt.executeUpdate() > 0;
        } catch (SQLException e) {
            e.printStackTrace();
            return false;
        }
    }

    public boolean deleteProduct(int productId) {
        String deleteAlerts = "DELETE FROM alerts WHERE product_id = ?";
        String deleteMovements = "DELETE FROM stock_movements WHERE product_id = ?";
        String deleteSales = "DELETE FROM sales WHERE product_id = ?";
        String deleteProduct = "DELETE FROM products WHERE product_id = ?";

        try (Connection conn = DBConnection.getConnection()) {
            try (PreparedStatement s1 = conn.prepareStatement(deleteAlerts)) {
                s1.setInt(1, productId);
                s1.executeUpdate();
            }
            try (PreparedStatement s2 = conn.prepareStatement(deleteMovements)) {
                s2.setInt(1, productId);
                s2.executeUpdate();
            }
            try (PreparedStatement s3 = conn.prepareStatement(deleteSales)) {
                s3.setInt(1, productId);
                s3.executeUpdate();
            }
            try (PreparedStatement s4 = conn.prepareStatement(deleteProduct)) {
                s4.setInt(1, productId);
                return s4.executeUpdate() > 0;
            }
        } catch (SQLException e) {
            e.printStackTrace();
            return false;
        }
    }

    private Product mapResultSetToProduct(ResultSet rs) throws SQLException {
        Product p = new Product();
        p.setId(rs.getInt("product_id"));
        p.setSku(rs.getString("sku"));
        p.setName(rs.getString("name"));
        p.setCategory(rs.getString("category"));
        p.setPrice(rs.getDouble("price"));
        p.setCurrentStock(rs.getInt("current_stock"));
        p.setMinStock(rs.getInt("min_stock"));
        p.setMaxStock(rs.getInt("max_stock"));
        p.setSupplierId(rs.getInt("supplier_id"));
        return p;
    }
}