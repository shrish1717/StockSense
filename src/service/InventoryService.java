package service;

import dao.ProductDAO;
import dao.SaleDAO;
import model.Product;
import model.Sale;

public class InventoryService {
    private ProductDAO productDAO = new ProductDAO();
    private SaleDAO saleDAO = new SaleDAO();
    private AlertService alertService = new AlertService();

    // Add a new product to the shop
    public boolean addProduct(Product product) {
        if (product.getName() == null || product.getName().isEmpty() || product.getPrice() < 0) {
            return false;
        }
        return productDAO.insertProduct(product);
    }

    // Add incoming stock delivery
    public boolean addStock(int productId, int qtyToAdd, int forecast30Day) {
        if (qtyToAdd <= 0) return false;
        Product product = productDAO.getProductById(productId);
        if (product == null) return false;

        int updatedStock = product.getCurrentStock() + qtyToAdd;
        boolean updated = productDAO.updateStock(productId, updatedStock);
        if (updated) {
            product.setCurrentStock(updatedStock);
            alertService.evaluateStock(product, forecast30Day);
        }
        return updated;
    }

    // Record a customer sale and deduct stock
    public boolean recordSale(Sale sale, int forecast30Day) {
        if (sale.getQtySold() <= 0) return false;
        Product product = productDAO.getProductById(sale.getProductId());
        if (product == null || product.getCurrentStock() < sale.getQtySold()) {
            return false; // Not enough stock
        }

        boolean saleSaved = saleDAO.insertSale(sale);
        if (saleSaved) {
            int updatedStock = product.getCurrentStock() - sale.getQtySold();
            productDAO.updateStock(product.getId(), updatedStock);
            product.setCurrentStock(updatedStock);
            alertService.evaluateStock(product, forecast30Day);
            return true;
        }
        return false;
    }
}