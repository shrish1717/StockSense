package controller;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.google.gson.JsonSerializer;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import dao.AlertDAO;
import dao.ProductDAO;
import dao.SupplierDAO;
import model.Alert;
import model.Forecast;
import model.Product;
import model.Sale;
import model.Supplier;
import service.ForecastService;
import service.InventoryService;
import service.ReportService;
import util.DBConnection;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * DashboardController (Topic 4 — Member 4)
 *
 * Handles dashboard overview, alerts, demand/forecast chart series, restock actions,
 * and weekly CSV report downloads for the StockSense web frontend.
 *
 * Expected Main.java route registration:
 *   server.createContext("/api/dashboard", new DashboardController());
 *
 * Supported Endpoints:
 *   GET  /api/dashboard           -> Full dashboard JSON (summary, products, alerts, recentSales, suppliers, demandChart)
 *   GET  /api/dashboard/alerts    -> Active low-stock & overstock alerts JSON
 *   GET  /api/dashboard/charts    -> Demand & moving-average chart data (?productId=all|ID&days=7|14|30)
 *   GET  /api/dashboard/report    -> Weekly CSV download (via ReportService)
 *   POST /api/dashboard/restock   -> Add incoming stock ({ productId, quantity }) via InventoryService
 */
public class DashboardController implements HttpHandler {

    private final Gson gson = new GsonBuilder()
            .setDateFormat("yyyy-MM-dd")
            .registerTypeAdapter(LocalDate.class,
                    (JsonSerializer<LocalDate>) (src, t, ctx) -> new JsonPrimitive(src.toString()))
            .registerTypeAdapter(LocalDateTime.class,
                    (JsonSerializer<LocalDateTime>) (src, t, ctx) -> new JsonPrimitive(src.toString()))
            .create();

    private final ProductDAO productDAO;
    private final SupplierDAO supplierDAO;
    private final AlertDAO alertDAO;
    private final InventoryService inventoryService;
    private final ForecastService forecastService;
    private final ReportService reportService;

    public DashboardController() {
        this.productDAO = new ProductDAO();
        this.supplierDAO = new SupplierDAO();
        this.alertDAO = new AlertDAO();
        this.inventoryService = new InventoryService();
        this.forecastService = new ForecastService();
        this.reportService = new ReportService();
    }

    public DashboardController(
            ProductDAO productDAO,
            SupplierDAO supplierDAO,
            AlertDAO alertDAO,
            InventoryService inventoryService,
            ForecastService forecastService,
            ReportService reportService) {
        this.productDAO = productDAO;
        this.supplierDAO = supplierDAO;
        this.alertDAO = alertDAO;
        this.inventoryService = inventoryService;
        this.forecastService = forecastService;
        this.reportService = reportService;
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        addCorsHeaders(exchange.getResponseHeaders());

        String method = exchange.getRequestMethod();
        if ("OPTIONS".equalsIgnoreCase(method)) {
            exchange.sendResponseHeaders(204, -1);
            return;
        }

        String path = exchange.getRequestURI().getPath();
        Map<String, String> query = parseQueryParams(exchange.getRequestURI().getRawQuery());

        try {
            if ("POST".equalsIgnoreCase(method) && path.endsWith("/api/dashboard/restock")) {
                handleRestock(exchange);
                return;
            }

            if (!"GET".equalsIgnoreCase(method)) {
                sendJson(exchange, 405, Map.of("error", "Method not allowed."));
                return;
            }

            if (path.endsWith("/api/dashboard/report")) {
                handleWeeklyReport(exchange);
            } else if (path.endsWith("/api/dashboard/alerts")) {
                handleAlerts(exchange);
            } else if (path.endsWith("/api/dashboard/charts")) {
                handleCharts(exchange, query);
            } else if (path.endsWith("/api/dashboard") || path.endsWith("/api/dashboard/")) {
                handleDashboardSummary(exchange);
            } else {
                sendJson(exchange, 404, Map.of("error", "Unknown dashboard endpoint: " + path));
            }
        } catch (Exception ex) {
            ex.printStackTrace();
            sendJson(exchange, 500, Map.of(
                    "error", "Failed to process dashboard request",
                    "details", ex.getMessage() != null ? ex.getMessage() : "Internal server error"
            ));
        }
    }

    private void handleRestock(HttpExchange exchange) throws IOException {
        try (InputStreamReader reader = new InputStreamReader(exchange.getRequestBody(), StandardCharsets.UTF_8)) {
            JsonObject body = JsonParser.parseReader(reader).getAsJsonObject();
            int productId = body.get("productId").getAsInt();
            int quantity = body.get("quantity").getAsInt();

            int forecast30Day = 0;
            Product product = productDAO.getProductById(productId);
            if (product != null) {
                List<Sale> sales = fetchAllSales();
                Forecast forecast = buildForecastForProduct(product, groupSalesByProduct(sales));
                forecast30Day = (int) Math.round(forecast.getForecasted30DayDemand());
            }

            boolean updated = inventoryService.addStock(productId, quantity, forecast30Day);
            if (updated) {
                sendJson(exchange, 200, Map.of("status", "success", "message", "Stock updated"));
            } else {
                sendJson(exchange, 400, Map.of("status", "error", "message", "Invalid product or quantity"));
            }
        }
    }

    private void handleDashboardSummary(HttpExchange exchange) throws IOException {
        List<Product> products = safeList(productDAO.getAllProducts());
        List<Sale> sales = fetchAllSales();
        List<Supplier> suppliers = fetchSuppliersSafely();
        List<Alert> alerts = fetchAlertsSafely();

        Map<Integer, String> supplierNames = new HashMap<>();
        for (Supplier supplier : suppliers) {
            supplierNames.put(supplier.getId(), supplier.getName());
        }

        Map<Integer, List<ForecastService.SalesRecord>> salesByProduct = groupSalesByProduct(sales);
        Map<Integer, Product> productMap = new HashMap<>();
        List<Map<String, Object>> productRows = new ArrayList<>();
        int greenCount = 0;
        int yellowCount = 0;
        int redCount = 0;
        int totalUnits = 0;

        for (Product product : products) {
            productMap.put(product.getId(), product);
            int stock = product.getCurrentStock();
            int minStock = product.getMinStock();
            totalUnits += stock;

            Forecast forecast = buildForecastForProduct(product, salesByProduct);
            int forecast7d = (int) Math.round(forecast.getForecasted7DayDemand());
            int forecast30d = (int) Math.round(forecast.getForecasted30DayDemand());
            int effectiveReorderPt = Math.max(minStock, forecast.getReorderPoint());

            String status = computeStatusColor(stock, effectiveReorderPt, forecast30d, forecast.getStockStatus());
            switch (status) {
                case "RED" -> redCount++;
                case "YELLOW" -> yellowCount++;
                default -> greenCount++;
            }

            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", product.getId());
            row.put("sku", "PRD-" + product.getId());
            row.put("name", product.getName());
            row.put("category", product.getCategory());
            row.put("price", product.getPrice());
            row.put("currentStock", stock);
            row.put("minStock", effectiveReorderPt);
            row.put("leadTimeDays", product.getLeadTimeDays());
            row.put("maxStock", forecast30d > 0 ? forecast30d : Math.max(effectiveReorderPt * 4, 100));
            row.put("supplierId", product.getSupplierId());
            row.put("supplierName", supplierNames.getOrDefault(product.getSupplierId(), "Local Supplier"));
            row.put("forecast7d", forecast7d);
            row.put("orderQuantity", forecast.getOrderQuantity());
            row.put("status", status);
            productRows.add(row);
        }

        List<Map<String, Object>> enrichedAlerts = buildEnrichedAlerts(alerts, productMap, productRows);

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("totalProducts", products.size());
        summary.put("totalUnits", totalUnits);
        summary.put("healthyCount", greenCount);
        summary.put("warningCount", yellowCount);
        summary.put("criticalCount", redCount);
        summary.put("activeAlertCount", enrichedAlerts.size());

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("summary", summary);
        payload.put("products", productRows);
        payload.put("alerts", enrichedAlerts);
        payload.put("recentSales", sales);
        payload.put("suppliers", suppliers);
        payload.put("demandChart", buildDemandSeries(sales, "all", 14));

        sendJson(exchange, 200, payload);
    }

    private void handleAlerts(HttpExchange exchange) throws IOException {
        List<Product> products = safeList(productDAO.getAllProducts());
        Map<Integer, Product> productMap = new HashMap<>();
        for (Product product : products) {
            productMap.put(product.getId(), product);
        }
        List<Alert> alerts = fetchAlertsSafely();
        List<Map<String, Object>> enriched = buildEnrichedAlerts(alerts, productMap, Collections.emptyList());
        sendJson(exchange, 200, Map.of("alerts", enriched));
    }

    private void handleCharts(HttpExchange exchange, Map<String, String> query) throws IOException {
        String productId = query.getOrDefault("productId", "all");
        int days = 14;
        try {
            days = Math.max(1, Math.min(90, Integer.parseInt(query.getOrDefault("days", "14"))));
        } catch (NumberFormatException ignored) {
            days = 14;
        }

        List<Sale> sales = fetchAllSales();
        List<Map<String, Object>> series = buildDemandSeries(sales, productId, days);
        sendJson(exchange, 200, Map.of(
                "productId", productId,
                "days", days,
                "demandChart", series
        ));
    }

    private void handleWeeklyReport(HttpExchange exchange) throws IOException {
        List<Product> products = safeList(productDAO.getAllProducts());
        List<Sale> sales = fetchAllSales();
        Map<Integer, List<ForecastService.SalesRecord>> salesByProduct = groupSalesByProduct(sales);

        List<Forecast> forecasts = new ArrayList<>(products.size());
        for (Product product : products) {
            forecasts.add(buildForecastForProduct(product, salesByProduct));
        }

        LocalDate today = LocalDate.now();
        String filename = reportService.getSuggestedFileName(today);
        byte[] bytes = reportService.generateWeeklyCsvBytes(forecasts, today, true);

        Headers headers = exchange.getResponseHeaders();
        headers.set("Content-Type", "text/csv; charset=UTF-8");
        headers.set("Content-Disposition", "attachment; filename=\"" + filename + "\"");

        exchange.sendResponseHeaders(200, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private Forecast buildForecastForProduct(
            Product product, Map<Integer, List<ForecastService.SalesRecord>> salesByProduct) {
        ForecastService.ProductInput input = new ForecastService.ProductInput(
                product.getId(),
                "PRD-" + product.getId(),
                product.getName(),
                product.getCategory(),
                product.getCurrentStock(),
                Math.max(1, product.getLeadTimeDays()),
                0.0,
                0.0
        );
        List<ForecastService.SalesRecord> history = salesByProduct.getOrDefault(
                product.getId(), Collections.emptyList());
        return forecastService.generateForecast(input, history);
    }

    private Map<Integer, List<ForecastService.SalesRecord>> groupSalesByProduct(List<Sale> sales) {
        Map<Integer, List<ForecastService.SalesRecord>> grouped = new HashMap<>();
        for (Sale sale : sales) {
            LocalDate saleDate = parseSaleDate(sale.getSaleDate());
            if (saleDate == null || sale.getQtySold() < 0) {
                continue;
            }
            grouped.computeIfAbsent(sale.getProductId(), k -> new ArrayList<>())
                    .add(new ForecastService.SalesRecord(saleDate, sale.getQtySold()));
        }
        return grouped;
    }

    private List<Map<String, Object>> buildEnrichedAlerts(
            List<Alert> alerts,
            Map<Integer, Product> productMap,
            List<Map<String, Object>> productRows) {
        List<Map<String, Object>> enriched = new ArrayList<>();
        for (Alert alert : alerts) {
            Product prod = productMap.get(alert.getProductId());
            String severity = "LOW_STOCK".equalsIgnoreCase(alert.getType()) ? "RED" : "YELLOW";
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", alert.getId());
            row.put("productId", alert.getProductId());
            row.put("productName", prod != null ? prod.getName() : "Product #" + alert.getProductId());
            row.put("type", alert.getType());
            row.put("severity", severity);
            row.put("message", alert.getMessage());
            row.put("currentStock", prod != null ? prod.getCurrentStock() : 0);
            row.put("threshold", prod != null ? prod.getMinStock() : 0);
            row.put("createdAt", alert.getCreatedAt());
            enriched.add(row);
        }

        // If the alerts table hasn't been populated yet, surface live status alerts from inventory levels
        if (enriched.isEmpty() && !productRows.isEmpty()) {
            for (Map<String, Object> pRow : productRows) {
                String status = String.valueOf(pRow.get("status"));
                if ("GREEN".equals(status)) {
                    continue;
                }
                int stock = ((Number) pRow.get("currentStock")).intValue();
                int minStock = ((Number) pRow.get("minStock")).intValue();
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("id", "live-" + pRow.get("id"));
                row.put("productId", pRow.get("id"));
                row.put("productName", pRow.get("name"));
                row.put("type", "RED".equals(status) ? "LOW_STOCK" : "OVERSTOCK");
                row.put("severity", status);
                row.put("message", "RED".equals(status)
                        ? "Stock (" + stock + ") is at or below reorder threshold (" + minStock + ")."
                        : "Stock (" + stock + ") requires review against demand threshold.");
                row.put("currentStock", stock);
                row.put("threshold", minStock);
                row.put("createdAt", LocalDate.now().toString());
                enriched.add(row);
            }
        }
        return enriched;
    }

    /**
     * Reads sales history from MySQL directly (since SaleDAO currently only exposes insertSale).
     */
    private List<Sale> fetchAllSales() {
        List<Sale> sales = new ArrayList<>();
        String sql = "SELECT sale_id, product_id, quantity_sold, sale_date FROM sales ORDER BY sale_date DESC, sale_id DESC";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement stmt = conn != null ? conn.prepareStatement(sql) : null;
             ResultSet rs = stmt != null ? stmt.executeQuery() : null) {
            if (rs != null) {
                while (rs.next()) {
                    Sale sale = new Sale();
                    sale.setId(rs.getInt("sale_id"));
                    sale.setProductId(rs.getInt("product_id"));
                    sale.setQtySold(rs.getInt("quantity_sold"));
                    sale.setSaleDate(rs.getString("sale_date"));
                    sales.add(sale);
                }
            }
        } catch (Exception ex) {
            ex.printStackTrace();
        }
        return sales;
    }

    private List<Supplier> fetchSuppliersSafely() {
        try {
            return safeList(supplierDAO.getAllSuppliers());
        } catch (Exception ignored) {
            return Collections.emptyList();
        }
    }

    private List<Alert> fetchAlertsSafely() {
        try {
            return safeList(alertDAO.getAllAlerts());
        } catch (Exception ignored) {
            return Collections.emptyList();
        }
    }

    /**
     * Builds daily actual demand vs. 7-day trailing moving-average forecast series.
     */
    private List<Map<String, Object>> buildDemandSeries(List<Sale> sales, String productIdFilter, int days) {
        LocalDate today = LocalDate.now();
        Map<LocalDate, Integer> dailyTotals = new LinkedHashMap<>();
        for (int i = days + 7; i >= 0; i--) {
            dailyTotals.put(today.minusDays(i), 0);
        }

        boolean filterByProduct = productIdFilter != null && !"all".equalsIgnoreCase(productIdFilter);

        for (Sale sale : sales) {
            if (filterByProduct && !String.valueOf(sale.getProductId()).equals(productIdFilter)) {
                continue;
            }
            LocalDate saleDate = parseSaleDate(sale.getSaleDate());
            if (saleDate != null && dailyTotals.containsKey(saleDate)) {
                dailyTotals.put(saleDate, dailyTotals.get(saleDate) + sale.getQtySold());
            }
        }

        List<Map<String, Object>> series = new ArrayList<>();
        for (int i = days - 1; i >= 0; i--) {
            LocalDate date = today.minusDays(i);
            int actual = dailyTotals.getOrDefault(date, 0);

            double sum = 0;
            int count = 0;
            for (int k = 0; k < 7; k++) {
                LocalDate lookback = date.minusDays(k);
                if (dailyTotals.containsKey(lookback)) {
                    sum += dailyTotals.get(lookback);
                    count++;
                }
            }
            double forecast = count > 0 ? Math.round((sum / count) * 10.0) / 10.0 : actual;

            Map<String, Object> point = new LinkedHashMap<>();
            point.put("date", date.toString());
            point.put("label", date.toString().substring(5));
            point.put("actual", actual);
            point.put("forecast", forecast);
            series.add(point);
        }
        return series;
    }

    private LocalDate parseSaleDate(String rawDate) {
        if (rawDate == null || rawDate.isBlank()) {
            return null;
        }
        try {
            String trimmed = rawDate.trim();
            return LocalDate.parse(trimmed.substring(0, Math.min(10, trimmed.length())));
        } catch (Exception ignored) {
            return null;
        }
    }

    private String computeStatusColor(int currentStock, int minStock, int forecast30Day, String forecastStatus) {
        if (currentStock <= 0 || currentStock <= minStock
                || "OUT_OF_STOCK".equalsIgnoreCase(forecastStatus)
                || "REORDER_NOW".equalsIgnoreCase(forecastStatus)) {
            return "RED";
        }
        if ("LOW_STOCK".equalsIgnoreCase(forecastStatus)
                || "OVERSTOCK".equalsIgnoreCase(forecastStatus)
                || currentStock <= (int) Math.ceil(minStock * 1.35)
                || (forecast30Day > 0 && currentStock > forecast30Day)) {
            return "YELLOW";
        }
        return "GREEN";
    }

    private void addCorsHeaders(Headers headers) {
        headers.set("Access-Control-Allow-Origin", "*");
        headers.set("Access-Control-Allow-Methods", "GET, POST, PUT, DELETE, OPTIONS");
        headers.set("Access-Control-Allow-Headers", "Content-Type, Authorization");
    }

    private void sendJson(HttpExchange exchange, int statusCode, Object body) throws IOException {
        byte[] jsonBytes = gson.toJson(body).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
        exchange.sendResponseHeaders(statusCode, jsonBytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(jsonBytes);
        }
    }

    private Map<String, String> parseQueryParams(String rawQuery) {
        Map<String, String> params = new HashMap<>();
        if (rawQuery == null || rawQuery.isBlank()) {
            return params;
        }
        for (String pair : rawQuery.split("&")) {
            String[] parts = pair.split("=", 2);
            String key = URLDecoder.decode(parts[0], StandardCharsets.UTF_8);
            String val = parts.length > 1 ? URLDecoder.decode(parts[1], StandardCharsets.UTF_8) : "";
            params.put(key, val);
        }
        return params;
    }

    private <T> List<T> safeList(List<T> input) {
        return input != null ? input : Collections.emptyList();
    }
}
