package dao;

import model.Alert;
import util.DBConnection;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public class AlertDAO {

    public boolean insertAlert(Alert a) {
        String sql = "INSERT INTO alerts (product_id, alert_type, message) VALUES (?, ?, ?)";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {

            stmt.setInt(1, a.getProductId());
            stmt.setString(2, a.getType());
            stmt.setString(3, a.getMessage());

            return stmt.executeUpdate() > 0;
        } catch (SQLException e) {
            e.printStackTrace();
            return false;
        }
    }

    public boolean deleteAlertsByProductId(int productId) {
        String sql = "DELETE FROM alerts WHERE product_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {

            stmt.setInt(1, productId);
            return stmt.executeUpdate() >= 0;
        } catch (SQLException e) {
            e.printStackTrace();
            return false;
        }
    }

    public List<Alert> getAllAlerts() {
        List<Alert> alerts = new ArrayList<>();
        String sql = "SELECT * FROM alerts ORDER BY created_at DESC";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql);
             ResultSet rs = stmt.executeQuery()) {

            while (rs.next()) {
                Alert a = new Alert();
                a.setId(rs.getInt("alert_id"));
                a.setProductId(rs.getInt("product_id"));
                a.setType(rs.getString("alert_type"));
                a.setMessage(rs.getString("message"));
                a.setCreatedAt(rs.getString("created_at"));
                alerts.add(a);
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return alerts;
    }
}
