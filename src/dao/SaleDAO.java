package dao;

import model.Sale;
import util.DBConnection;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public class SaleDAO {

    public boolean insertSale(Sale s) {
        String sql = "INSERT INTO sales (product_id, quantity_sold, sale_date) VALUES (?, ?, ?)";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {

            stmt.setInt(1, s.getProductId());
            stmt.setInt(2, s.getQtySold());
            stmt.setString(3, s.getSaleDate());

            return stmt.executeUpdate() > 0;
        } catch (SQLException e) {
            e.printStackTrace();
            return false;
        }
    }

    public List<Sale> getAllSales() {
        List<Sale> sales = new ArrayList<>();
        String sql = "SELECT * FROM sales ORDER BY sale_date DESC";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql);
             ResultSet rs = stmt.executeQuery()) {

            while (rs.next()) {
                Sale s = new Sale();
                s.setId(rs.getInt("sale_id"));          // Changed from "id" to "sale_id"
                s.setProductId(rs.getInt("product_id"));
                s.setQtySold(rs.getInt("quantity_sold"));
                s.setSaleDate(rs.getString("sale_date"));
                sales.add(s);
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return sales;
    }
}