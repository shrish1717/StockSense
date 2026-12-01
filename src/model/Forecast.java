package model;

import java.time.LocalDate;

/**
 * Plain data model representing demand forecast, reorder thresholds,
 * and replenishment recommendations for a single product.
 *
 * <p>Uses standard JavaBean getters/setters and ISO-8601 date strings so it
 * serializes cleanly with Gson without custom type adapters.
 */
public class Forecast {

    private int productId;
    private String sku;
    private String productName;
    private String category;
    private int currentStock;
    private int leadTimeDays;

    private double dailyAvg7Day;
    private double dailyAvg30Day;
    private double forecasted7DayDemand;
    private double forecasted30DayDemand;

    private int safetyStock;
    private int reorderPoint;
    private int orderQuantity;
    private boolean reorderNeeded;

    private double daysOfStockRemaining;
    private String stockStatus;
    private String forecastDate;

    /**
     * Default no-arg constructor for frameworks and JSON serialization.
     */
    public Forecast() {
        this.sku = "";
        this.productName = "";
        this.category = "";
        this.stockStatus = "HEALTHY";
        this.forecastDate = LocalDate.now().toString();
    }

    /**
     * Constructs a populated Forecast record.
     */
    public Forecast(
            int productId,
            String sku,
            String productName,
            String category,
            int currentStock,
            int leadTimeDays,
            double dailyAvg7Day,
            double dailyAvg30Day,
            double forecasted7DayDemand,
            double forecasted30DayDemand,
            int safetyStock,
            int reorderPoint,
            int orderQuantity,
            boolean reorderNeeded,
            double daysOfStockRemaining,
            String stockStatus,
            String forecastDate) {
        this.productId = productId;
        this.sku = sku != null ? sku : "";
        this.productName = productName != null ? productName : "";
        this.category = category != null ? category : "";
        this.currentStock = currentStock;
        this.leadTimeDays = leadTimeDays;
        this.dailyAvg7Day = dailyAvg7Day;
        this.dailyAvg30Day = dailyAvg30Day;
        this.forecasted7DayDemand = forecasted7DayDemand;
        this.forecasted30DayDemand = forecasted30DayDemand;
        this.safetyStock = safetyStock;
        this.reorderPoint = reorderPoint;
        this.orderQuantity = orderQuantity;
        this.reorderNeeded = reorderNeeded;
        this.daysOfStockRemaining = daysOfStockRemaining;
        this.stockStatus = stockStatus != null ? stockStatus : "HEALTHY";
        this.forecastDate = forecastDate != null ? forecastDate : LocalDate.now().toString();
    }

    public int getProductId() {
        return productId;
    }

    public void setProductId(int productId) {
        this.productId = productId;
    }

    public String getSku() {
        return sku;
    }

    public void setSku(String sku) {
        this.sku = sku != null ? sku : "";
    }

    public String getProductName() {
        return productName;
    }

    public void setProductName(String productName) {
        this.productName = productName != null ? productName : "";
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category != null ? category : "";
    }

    public int getCurrentStock() {
        return currentStock;
    }

    public void setCurrentStock(int currentStock) {
        this.currentStock = currentStock;
    }

    public int getLeadTimeDays() {
        return leadTimeDays;
    }

    public void setLeadTimeDays(int leadTimeDays) {
        this.leadTimeDays = leadTimeDays;
    }

    public double getDailyAvg7Day() {
        return dailyAvg7Day;
    }

    public void setDailyAvg7Day(double dailyAvg7Day) {
        this.dailyAvg7Day = dailyAvg7Day;
    }

    public double getDailyAvg30Day() {
        return dailyAvg30Day;
    }

    public void setDailyAvg30Day(double dailyAvg30Day) {
        this.dailyAvg30Day = dailyAvg30Day;
    }

    public double getForecasted7DayDemand() {
        return forecasted7DayDemand;
    }

    public void setForecasted7DayDemand(double forecasted7DayDemand) {
        this.forecasted7DayDemand = forecasted7DayDemand;
    }

    public double getForecasted30DayDemand() {
        return forecasted30DayDemand;
    }

    public void setForecasted30DayDemand(double forecasted30DayDemand) {
        this.forecasted30DayDemand = forecasted30DayDemand;
    }

    public int getSafetyStock() {
        return safetyStock;
    }

    public void setSafetyStock(int safetyStock) {
        this.safetyStock = safetyStock;
    }

    public int getReorderPoint() {
        return reorderPoint;
    }

    public void setReorderPoint(int reorderPoint) {
        this.reorderPoint = reorderPoint;
    }

    public int getOrderQuantity() {
        return orderQuantity;
    }

    public void setOrderQuantity(int orderQuantity) {
        this.orderQuantity = orderQuantity;
    }

    public boolean isReorderNeeded() {
        return reorderNeeded;
    }

    public void setReorderNeeded(boolean reorderNeeded) {
        this.reorderNeeded = reorderNeeded;
    }

    public double getDaysOfStockRemaining() {
        return daysOfStockRemaining;
    }

    public void setDaysOfStockRemaining(double daysOfStockRemaining) {
        this.daysOfStockRemaining = daysOfStockRemaining;
    }

    public String getStockStatus() {
        return stockStatus;
    }

    public void setStockStatus(String stockStatus) {
        this.stockStatus = stockStatus != null ? stockStatus : "HEALTHY";
    }

    public String getForecastDate() {
        return forecastDate;
    }

    public void setForecastDate(String forecastDate) {
        this.forecastDate = forecastDate != null ? forecastDate : "";
    }

    @Override
    public String toString() {
        return "Forecast{"
                + "productId=" + productId
                + ", sku='" + sku + '\''
                + ", productName='" + productName + '\''
                + ", currentStock=" + currentStock
                + ", dailyAvg7Day=" + dailyAvg7Day
                + ", dailyAvg30Day=" + dailyAvg30Day
                + ", forecasted7DayDemand=" + forecasted7DayDemand
                + ", forecasted30DayDemand=" + forecasted30DayDemand
                + ", safetyStock=" + safetyStock
                + ", reorderPoint=" + reorderPoint
                + ", orderQuantity=" + orderQuantity
                + ", reorderNeeded=" + reorderNeeded
                + ", stockStatus='" + stockStatus + '\''
                + ", forecastDate='" + forecastDate + '\''
                + '}';
    }
}
