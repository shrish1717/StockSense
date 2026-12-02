package controller;

import com.google.gson.Gson;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import dao.ProductDAO;
import model.Product;
import service.InventoryService;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

public class ProductController implements HttpHandler {
    private ProductDAO productDAO = new ProductDAO();
    private InventoryService inventoryService = new InventoryService();
    private Gson gson = new Gson();

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        String method = exchange.getRequestMethod();
        exchange.getResponseHeaders().add("Content-Type", "application/json");

        if ("GET".equalsIgnoreCase(method)) {
            List<Product> products = productDAO.getAllProducts();
            sendResponse(exchange, 200, gson.toJson(products));
        } else if ("POST".equalsIgnoreCase(method)) {
            InputStreamReader reader = new InputStreamReader(exchange.getRequestBody(), StandardCharsets.UTF_8);
            Product newProduct = gson.fromJson(reader, Product.class);
            boolean saved = inventoryService.addProduct(newProduct);

            if (saved) {
                sendResponse(exchange, 201, "{\"status\":\"success\",\"message\":\"Product added\"}");
            } else {
                sendResponse(exchange, 400, "{\"status\":\"error\",\"message\":\"Invalid product data\"}");
            }
        } else if ("DELETE".equalsIgnoreCase(method)) {
            int productId = extractProductId(exchange);
            if (productId > 0 && productDAO.deleteProduct(productId)) {
                sendResponse(exchange, 200, "{\"status\":\"success\",\"message\":\"Product deleted\"}");
            } else {
                sendResponse(exchange, 400, "{\"status\":\"error\",\"message\":\"Failed to delete product\"}");
            }
        } else {
            sendResponse(exchange, 405, "{\"status\":\"error\",\"message\":\"Method not allowed\"}");
        }
    }

    private int extractProductId(HttpExchange exchange) {
        try {
            String query = exchange.getRequestURI().getQuery(); // e.g., id=5
            if (query != null && query.contains("id=")) {
                return Integer.parseInt(query.split("id=")[1].split("&")[0]);
            }
            String path = exchange.getRequestURI().getPath();   // e.g., /api/products/5
            if (path != null && path.matches(".*/api/products/\\d+")) {
                return Integer.parseInt(path.substring(path.lastIndexOf('/') + 1));
            }
        } catch (NumberFormatException ignored) {
        }
        return -1;
    }

    private void sendResponse(HttpExchange exchange, int statusCode, String response) throws IOException {
        byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(statusCode, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }
}