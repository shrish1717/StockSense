package service;

import model.Forecast;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Demand forecasting and inventory replenishment service.
 *
 * <p>Computes 7-day and 30-day moving averages from historical sales,
 * statistical safety stock, reorder point (ROP), and optimal order quantity
 * using either Economic Order Quantity (EOQ) or target-cycle replenishment.
 */
public class ForecastService {

    public static final int SHORT_WINDOW_DAYS = 7;
    public static final int LONG_WINDOW_DAYS = 30;
    public static final double DEFAULT_SERVICE_LEVEL_Z = 1.65; // ~95% service level
    public static final int DEFAULT_REVIEW_PERIOD_DAYS = 30;
    public static final double DEFAULT_OVERSTOCK_DAYS = 90.0;
    public static final double MAX_DAYS_REMAINING_CAP = 999.0;

    private static final double SHORT_TERM_WEIGHT = 0.4;
    private static final double LONG_TERM_WEIGHT = 0.6;

    private final double serviceLevelZ;
    private final int reviewPeriodDays;
    private final double overstockCoverageDays;

    /**
     * Lightweight representation of a single historical sale entry.
     * Decouples forecasting math from database/model implementations owned by other modules.
     */
    public static class SalesRecord {
        private final LocalDate saleDate;
        private final int quantitySold;

        public SalesRecord(LocalDate saleDate, int quantitySold) {
            if (saleDate == null) {
                throw new IllegalArgumentException("saleDate must not be null");
            }
            if (quantitySold < 0) {
                throw new IllegalArgumentException("quantitySold must not be negative");
            }
            this.saleDate = saleDate;
            this.quantitySold = quantitySold;
        }

        public SalesRecord(String isoDate, int quantitySold) {
            this(LocalDate.parse(isoDate), quantitySold);
        }

        public LocalDate getSaleDate() {
            return saleDate;
        }

        public int getQuantitySold() {
            return quantitySold;
        }
    }

    /**
     * Lightweight product parameters needed to generate a demand forecast and reorder plan.
     */
    public static class ProductInput {
        private final int productId;
        private final String sku;
        private final String productName;
        private final String category;
        private final int currentStock;
        private final int leadTimeDays;
        private final double orderingCost;
        private final double annualHoldingCostPerUnit;

        public ProductInput(int productId, String productName, int currentStock, int leadTimeDays) {
            this(productId, "", productName, "", currentStock, leadTimeDays, 0.0, 0.0);
        }

        public ProductInput(
                int productId,
                String sku,
                String productName,
                String category,
                int currentStock,
                int leadTimeDays,
                double orderingCost,
                double annualHoldingCostPerUnit) {
            this.productId = productId;
            this.sku = sku != null ? sku : "";
            this.productName = productName != null ? productName : "";
            this.category = category != null ? category : "";
            this.currentStock = Math.max(0, currentStock);
            this.leadTimeDays = Math.max(0, leadTimeDays);
            this.orderingCost = Math.max(0.0, orderingCost);
            this.annualHoldingCostPerUnit = Math.max(0.0, annualHoldingCostPerUnit);
        }

        public int getProductId() {
            return productId;
        }

        public String getSku() {
            return sku;
        }

        public String getProductName() {
            return productName;
        }

        public String getCategory() {
            return category;
        }

        public int getCurrentStock() {
            return currentStock;
        }

        public int getLeadTimeDays() {
            return leadTimeDays;
        }

        public double getOrderingCost() {
            return orderingCost;
        }

        public double getAnnualHoldingCostPerUnit() {
            return annualHoldingCostPerUnit;
        }
    }

    /**
     * Creates a ForecastService with default parameters:
     * 95% service level (Z=1.65), 30-day replenishment cycle, 90-day overstock threshold.
     */
    public ForecastService() {
        this(DEFAULT_SERVICE_LEVEL_Z, DEFAULT_REVIEW_PERIOD_DAYS, DEFAULT_OVERSTOCK_DAYS);
    }

    /**
     * Creates a ForecastService with custom replenishment policy parameters.
     */
    public ForecastService(double serviceLevelZ, int reviewPeriodDays, double overstockCoverageDays) {
        if (serviceLevelZ < 0) {
            throw new IllegalArgumentException("serviceLevelZ must be non-negative");
        }
        if (reviewPeriodDays <= 0) {
            throw new IllegalArgumentException("reviewPeriodDays must be positive");
        }
        if (overstockCoverageDays <= 0) {
            throw new IllegalArgumentException("overstockCoverageDays must be positive");
        }
        this.serviceLevelZ = serviceLevelZ;
        this.reviewPeriodDays = reviewPeriodDays;
        this.overstockCoverageDays = overstockCoverageDays;
    }

    /**
     * Builds an ordered list of daily total sales quantities for the calendar window
     * {@code [asOfDate - (windowDays - 1), asOfDate]} inclusive, filling days with no
     * transactions as 0 and summing multiple sales on the same date.
     */
    public List<Integer> buildDailySalesWindow(
            List<SalesRecord> salesHistory, int windowDays, LocalDate asOfDate) {
        validatePositiveWindow(windowDays);
        if (asOfDate == null) {
            throw new IllegalArgumentException("asOfDate must not be null");
        }

        LocalDate startDate = asOfDate.minusDays(windowDays - 1L);
        int[] dailyTotals = new int[windowDays];

        if (salesHistory != null) {
            for (SalesRecord record : salesHistory) {
                if (record == null) {
                    continue;
                }
                LocalDate date = record.getSaleDate();
                if (!date.isBefore(startDate) && !date.isAfter(asOfDate)) {
                    int dayIndex = (int) ChronoUnit.DAYS.between(startDate, date);
                    dailyTotals[dayIndex] += record.getQuantitySold();
                }
            }
        }

        List<Integer> result = new ArrayList<>(windowDays);
        for (int total : dailyTotals) {
            result.add(total);
        }
        return result;
    }

    /**
     * Calculates the calendar-aware Simple Moving Average (units/day) over {@code windowDays}
     * ending on {@code asOfDate}. Missing days count as 0 sales so slow-moving items are not
     * overstated.
     */
    public double calculateMovingAverage(
            List<SalesRecord> salesHistory, int windowDays, LocalDate asOfDate) {
        List<Integer> dailyWindow = buildDailySalesWindow(salesHistory, windowDays, asOfDate);
        return calculateMovingAverage(dailyWindow, windowDays);
    }

    /**
     * Calculates the Simple Moving Average over the most recent {@code min(windowDays, size)}
     * entries in an already-constructed daily sales list.
     */
    public double calculateMovingAverage(List<Integer> dailySales, int windowDays) {
        validatePositiveWindow(windowDays);
        if (dailySales == null || dailySales.isEmpty()) {
            return 0.0;
        }

        int count = Math.min(windowDays, dailySales.size());
        int startIndex = dailySales.size() - count;
        double sum = 0.0;
        for (int i = startIndex; i < dailySales.size(); i++) {
            Integer qty = dailySales.get(i);
            if (qty != null && qty > 0) {
                sum += qty;
            }
        }
        return sum / count;
    }

    /**
     * Computes a trailing moving-average series aligned index-by-index with {@code dailySales},
     * suitable for plotting demand trend lines on dashboard charts.
     */
    public List<Double> calculateMovingAverageSeries(List<Integer> dailySales, int windowDays) {
        validatePositiveWindow(windowDays);
        if (dailySales == null || dailySales.isEmpty()) {
            return Collections.emptyList();
        }

        List<Double> series = new ArrayList<>(dailySales.size());
        double rollingSum = 0.0;
        for (int i = 0; i < dailySales.size(); i++) {
            int current = safePositiveInt(dailySales.get(i));
            rollingSum += current;
            if (i >= windowDays) {
                rollingSum -= safePositiveInt(dailySales.get(i - windowDays));
            }
            int activeWindow = Math.min(i + 1, windowDays);
            series.add(round2(rollingSum / activeWindow));
        }
        return series;
    }

    /**
     * Computes sample standard deviation of daily demand across the given daily quantities.
     */
    public double calculateDailyDemandStdDev(List<Integer> dailySales) {
        if (dailySales == null || dailySales.size() <= 1) {
            return 0.0;
        }

        int n = dailySales.size();
        double sum = 0.0;
        for (Integer value : dailySales) {
            sum += safePositiveInt(value);
        }
        double mean = sum / n;

        double squaredDiffSum = 0.0;
        for (Integer value : dailySales) {
            double diff = safePositiveInt(value) - mean;
            squaredDiffSum += diff * diff;
        }
        return Math.sqrt(squaredDiffSum / (n - 1));
    }

    /**
     * Computes safety stock using demand variability and lead time:
     * {@code ceil(Z * dailyStdDev * sqrt(leadTimeDays))}.
     */
    public int calculateSafetyStock(double dailyDemandStdDev, int leadTimeDays) {
        return calculateSafetyStock(dailyDemandStdDev, leadTimeDays, this.serviceLevelZ);
    }

    /**
     * Computes safety stock for an explicit service-level Z-score.
     */
    public int calculateSafetyStock(double dailyDemandStdDev, int leadTimeDays, double zScore) {
        if (dailyDemandStdDev <= 0 || leadTimeDays <= 0 || zScore <= 0) {
            return 0;
        }
        return (int) Math.ceil(zScore * dailyDemandStdDev * Math.sqrt(leadTimeDays));
    }

    /**
     * Computes the Reorder Point (when to order):
     * {@code ceil(avgDailyDemand * leadTimeDays) + safetyStock}.
     */
    public int calculateReorderPoint(double avgDailyDemand, int leadTimeDays, int safetyStock) {
        double cleanDemand = Math.max(0.0, avgDailyDemand);
        int cleanLeadTime = Math.max(0, leadTimeDays);
        int cleanSafety = Math.max(0, safetyStock);
        return (int) Math.ceil(cleanDemand * cleanLeadTime) + cleanSafety;
    }

    /**
     * Computes Economic Order Quantity (EOQ) when ordering and holding costs are available:
     * {@code ceil(sqrt((2 * annualDemand * orderingCost) / annualHoldingCostPerUnit))}.
     */
    public int calculateEOQ(
            double avgDailyDemand, double orderingCost, double annualHoldingCostPerUnit) {
        double annualDemand = Math.max(0.0, avgDailyDemand) * 365.0;
        if (annualDemand <= 0 || orderingCost <= 0 || annualHoldingCostPerUnit <= 0) {
            return 0;
        }
        return (int) Math.ceil(Math.sqrt((2.0 * annualDemand * orderingCost) / annualHoldingCostPerUnit));
    }

    /**
     * Computes how many units to order using a target-stock replenishment cycle:
     * returns 0 if stock is currently above {@code reorderPoint}; otherwise brings inventory
     * up to {@code ceil(avgDailyDemand * (reviewPeriodDays + leadTimeDays)) + safetyStock}.
     */
    public int calculateOrderQuantity(
            double avgDailyDemand,
            int currentStock,
            int leadTimeDays,
            int safetyStock,
            int reviewPeriodDays) {
        if (avgDailyDemand <= 0 || reviewPeriodDays <= 0) {
            return 0;
        }
        int reorderPoint = calculateReorderPoint(avgDailyDemand, leadTimeDays, safetyStock);
        if (currentStock > reorderPoint) {
            return 0;
        }
        int targetStock = (int) Math.ceil(
                avgDailyDemand * (Math.max(0, leadTimeDays) + reviewPeriodDays))
                + Math.max(0, safetyStock);
        return Math.max(1, targetStock - Math.max(0, currentStock));
    }

    /**
     * Generates a complete demand forecast and reorder plan as of today.
     */
    public Forecast generateForecast(ProductInput product, List<SalesRecord> salesHistory) {
        return generateForecast(product, salesHistory, LocalDate.now());
    }

    /**
     * Generates a complete demand forecast and reorder plan for a product as of {@code asOfDate}.
     */
    public Forecast generateForecast(
            ProductInput product, List<SalesRecord> salesHistory, LocalDate asOfDate) {
        if (product == null) {
            throw new IllegalArgumentException("product must not be null");
        }
        if (asOfDate == null) {
            throw new IllegalArgumentException("asOfDate must not be null");
        }

        List<Integer> window30 = buildDailySalesWindow(salesHistory, LONG_WINDOW_DAYS, asOfDate);
        List<Integer> window7 = window30.subList(LONG_WINDOW_DAYS - SHORT_WINDOW_DAYS, LONG_WINDOW_DAYS);

        double avg7 = calculateMovingAverage(window7, SHORT_WINDOW_DAYS);
        double avg30 = calculateMovingAverage(window30, LONG_WINDOW_DAYS);
        double effectiveDemand = computeEffectiveDailyDemand(avg7, avg30);

        double forecast7Day = avg7 * SHORT_WINDOW_DAYS;
        double forecast30Day = avg30 * LONG_WINDOW_DAYS;

        double dailyStdDev = calculateDailyDemandStdDev(window30);
        int safetyStock = calculateSafetyStock(dailyStdDev, product.getLeadTimeDays());
        int reorderPoint = calculateReorderPoint(
                effectiveDemand, product.getLeadTimeDays(), safetyStock);

        boolean reorderNeeded = effectiveDemand > 0 && product.getCurrentStock() <= reorderPoint;
        int orderQuantity = resolveOrderQuantity(
                product, effectiveDemand, safetyStock, reorderPoint, reorderNeeded);

        double daysRemaining = computeDaysRemaining(product.getCurrentStock(), effectiveDemand);
        String status = classifyStockStatus(
                product.getCurrentStock(), reorderPoint, product.getLeadTimeDays(),
                effectiveDemand, daysRemaining);

        return new Forecast(
                product.getProductId(),
                product.getSku(),
                product.getProductName(),
                product.getCategory(),
                product.getCurrentStock(),
                product.getLeadTimeDays(),
                round2(avg7),
                round2(avg30),
                round2(forecast7Day),
                round2(forecast30Day),
                safetyStock,
                reorderPoint,
                orderQuantity,
                reorderNeeded,
                round2(daysRemaining),
                status,
                asOfDate.toString());
    }

    /**
     * Convenience overload for callers passing primitive product attributes directly.
     */
    public Forecast generateForecast(
            int productId,
            String productName,
            int currentStock,
            int leadTimeDays,
            List<SalesRecord> salesHistory) {
        return generateForecast(
                new ProductInput(productId, productName, currentStock, leadTimeDays),
                salesHistory,
                LocalDate.now());
    }

    /**
     * Generates forecasts for all supplied products using their respective sales histories.
     */
    public List<Forecast> generateAllForecasts(
            List<ProductInput> products,
            Map<Integer, List<SalesRecord>> salesByProduct,
            LocalDate asOfDate) {
        if (products == null || products.isEmpty()) {
            return Collections.emptyList();
        }
        Map<Integer, List<SalesRecord>> safeSalesMap =
                salesByProduct != null ? salesByProduct : new HashMap<>();
        LocalDate effectiveDate = asOfDate != null ? asOfDate : LocalDate.now();

        List<Forecast> forecasts = new ArrayList<>(products.size());
        for (ProductInput product : products) {
            if (product == null) {
                continue;
            }
            List<SalesRecord> history = safeSalesMap.getOrDefault(
                    product.getProductId(), Collections.emptyList());
            forecasts.add(generateForecast(product, history, effectiveDate));
        }
        return forecasts;
    }

    /**
     * Classifies inventory health into actionable statuses for dashboard badges and CSV reports.
     */
    public String classifyStockStatus(
            int currentStock,
            int reorderPoint,
            int leadTimeDays,
            double effectiveDailyDemand,
            double daysOfStockRemaining) {
        if (currentStock <= 0) {
            return "OUT_OF_STOCK";
        }
        if (effectiveDailyDemand <= 0) {
            return "HEALTHY";
        }
        if (currentStock <= reorderPoint) {
            return "REORDER_NOW";
        }
        if (daysOfStockRemaining <= leadTimeDays + 3.0) {
            return "LOW_STOCK";
        }
        if (daysOfStockRemaining > overstockCoverageDays) {
            return "OVERSTOCK";
        }
        return "HEALTHY";
    }

    private double computeEffectiveDailyDemand(double avg7, double avg30) {
        if (avg7 <= 0 && avg30 <= 0) {
            return 0.0;
        }
        return (SHORT_TERM_WEIGHT * avg7) + (LONG_TERM_WEIGHT * avg30);
    }

    private int resolveOrderQuantity(
            ProductInput product,
            double effectiveDemand,
            int safetyStock,
            int reorderPoint,
            boolean reorderNeeded) {
        if (!reorderNeeded) {
            return 0;
        }
        if (product.getOrderingCost() > 0 && product.getAnnualHoldingCostPerUnit() > 0) {
            int eoq = calculateEOQ(
                    effectiveDemand,
                    product.getOrderingCost(),
                    product.getAnnualHoldingCostPerUnit());
            int minimumToClearReorder = Math.max(1, (reorderPoint - product.getCurrentStock()) + 1);
            return Math.max(eoq, minimumToClearReorder);
        }
        return calculateOrderQuantity(
                effectiveDemand,
                product.getCurrentStock(),
                product.getLeadTimeDays(),
                safetyStock,
                reviewPeriodDays);
    }

    private double computeDaysRemaining(int currentStock, double effectiveDailyDemand) {
        if (currentStock <= 0) {
            return 0.0;
        }
        if (effectiveDailyDemand <= 0) {
            return MAX_DAYS_REMAINING_CAP;
        }
        return Math.min(MAX_DAYS_REMAINING_CAP, currentStock / effectiveDailyDemand);
    }

    private static int safePositiveInt(Integer value) {
        return value != null && value > 0 ? value : 0;
    }

    private static void validatePositiveWindow(int windowDays) {
        if (windowDays <= 0) {
            throw new IllegalArgumentException("windowDays must be positive");
        }
    }

    private static double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
