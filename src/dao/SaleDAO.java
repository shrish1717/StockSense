package dao;

import model.Sale;
import util.DBConnection;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;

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
}
