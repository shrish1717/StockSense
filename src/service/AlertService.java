package service;

import dao.AlertDAO;
import model.Alert;
import model.Product;

public class AlertService {
    private AlertDAO alertDAO = new AlertDAO();

    public void evaluateStock(Product product, int forecast30Day) {
        if (product == null) return;

        // Clear old alerts for this product before re-evaluating
        alertDAO.deleteAlertsByProductId(product.getId());

        // Red Alert: Low Stock
        if (product.getCurrentStock() <= product.getMinStock()) {
            Alert alert = new Alert();
            alert.setProductId(product.getId());
            alert.setType("LOW_STOCK");
            alert.setMessage("Low stock alert: " + product.getName() + " has only " + product.getCurrentStock() + " units left.");
            alertDAO.insertAlert(alert);
        } 
        // Yellow Alert: Overstock (stock exceeds 30-day predicted demand)
        else if (forecast30Day > 0 && product.getCurrentStock() > forecast30Day) {
            Alert alert = new Alert();
            alert.setProductId(product.getId());
            alert.setType("OVERSTOCK");
            alert.setMessage("Overstock alert: " + product.getName() + " (" + product.getCurrentStock() + " units) exceeds 30-day demand (" + forecast30Day + ").");
            alertDAO.insertAlert(alert);
        }
    }
}
