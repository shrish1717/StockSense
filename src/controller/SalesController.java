package controller;

import com.google.gson.Gson;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import model.Sale;
import service.InventoryService;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

public class SalesController implements HttpHandler {
    private InventoryService inventoryService = new InventoryService();
    private Gson gson = new Gson();
    
@Override
    public void handle(HttpExchange exchange) throws IOException {
        exchange.getResponseHeaders().add("Content-Type", "application/json");

        if ("GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            String json = gson.toJson(new dao.SaleDAO().getAllSales());
            sendResponse(exchange, 200, json);
        } else if ("POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            InputStreamReader reader = new InputStreamReader(exchange.getRequestBody(), StandardCharsets.UTF_8);
            Sale sale = gson.fromJson(reader, Sale.class);

            // Default 30-day forecast threshold (0 skips overstock check until ForecastService connects)
            boolean recorded = inventoryService.recordSale(sale, 0);

            if (recorded) {
                sendResponse(exchange, 200, "{\"status\":\"success\",\"message\":\"Sale recorded and stock updated\"}");
            } else {
                sendResponse(exchange, 400, "{\"status\":\"error\",\"message\":\"Insufficient stock or invalid product\"}");
            }
        } else {
            sendResponse(exchange, 405, "{\"status\":\"error\",\"message\":\"Method not allowed\"}");
        }
    }

    private void sendResponse(HttpExchange exchange, int statusCode, String response) throws IOException {
        byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(statusCode, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }
}