package service;

import model.Forecast;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Generates weekly CSV demand-forecast and reorder reports from {@link Forecast} data.
 */
public class ReportService {

    private static final String LINE_SEPARATOR = "\r\n";

    private static final String[] CSV_HEADERS = {
        "Product ID",
        "SKU",
        "Product Name",
        "Category",
        "Current Stock",
        "Lead Time (Days)",
        "7-Day Moving Avg (Units/Day)",
        "30-Day Moving Avg (Units/Day)",
        "Next 7-Day Forecast (Units)",
        "Next 30-Day Forecast (Units)",
        "Safety Stock",
        "Reorder Point",
        "Order Quantity",
        "Reorder Needed",
        "Days of Stock Remaining",
        "Stock Status",
        "Forecast Date",
        "Report Week Ending"
    };

    private static final Map<String, Integer> STATUS_PRIORITY = Map.of(
            "OUT_OF_STOCK", 1,
            "REORDER_NOW", 2,
            "LOW_STOCK", 3,
            "OVERSTOCK", 4,
            "HEALTHY", 5
    );

    /**
     * Generates a weekly CSV report as a string using today's date as the report week-ending date.
     */
    public String generateWeeklyCsv(List<Forecast> forecasts) {
        return generateWeeklyCsv(forecasts, LocalDate.now(), false);
    }

    /**
     * Generates a weekly CSV report with an explicit report week-ending date.
     */
    public String generateWeeklyCsv(List<Forecast> forecasts, LocalDate reportDate) {
        return generateWeeklyCsv(forecasts, reportDate, false);
    }

    /**
     * Generates a weekly CSV report with optional urgency-first sorting
     * (OUT_OF_STOCK and REORDER_NOW items first).
     */
    public String generateWeeklyCsv(
            List<Forecast> forecasts, LocalDate reportDate, boolean prioritizeUrgentReorders) {
        LocalDate effectiveDate = reportDate != null ? reportDate : LocalDate.now();
        List<Forecast> rows = prepareRows(forecasts, prioritizeUrgentReorders);

        StringBuilder sb = new StringBuilder();
        appendRow(sb, CSV_HEADERS);

        String weekEnding = effectiveDate.toString();
        for (Forecast forecast : rows) {
            if (forecast == null) {
                continue;
            }
            appendRow(sb, new String[] {
                String.valueOf(forecast.getProductId()),
                sanitizeTextCell(forecast.getSku()),
                sanitizeTextCell(forecast.getProductName()),
                sanitizeTextCell(forecast.getCategory()),
                String.valueOf(forecast.getCurrentStock()),
                String.valueOf(forecast.getLeadTimeDays()),
                formatDecimal(forecast.getDailyAvg7Day()),
                formatDecimal(forecast.getDailyAvg30Day()),
                formatDecimal(forecast.getForecasted7DayDemand()),
                formatDecimal(forecast.getForecasted30DayDemand()),
                String.valueOf(forecast.getSafetyStock()),
                String.valueOf(forecast.getReorderPoint()),
                String.valueOf(forecast.getOrderQuantity()),
                forecast.isReorderNeeded() ? "YES" : "NO",
                formatDecimal(forecast.getDaysOfStockRemaining()),
                sanitizeTextCell(forecast.getStockStatus()),
                sanitizeTextCell(forecast.getForecastDate()),
                weekEnding
            });
        }
        return sb.toString();
    }

    /**
     * Generates UTF-8 encoded CSV bytes suitable for direct HTTP attachment downloads.
     */
    public byte[] generateWeeklyCsvBytes(List<Forecast> forecasts) {
        return generateWeeklyCsv(forecasts).getBytes(StandardCharsets.UTF_8);
    }

    /**
     * Generates UTF-8 encoded CSV bytes with an explicit report date and sort preference.
     */
    public byte[] generateWeeklyCsvBytes(
            List<Forecast> forecasts, LocalDate reportDate, boolean prioritizeUrgentReorders) {
        return generateWeeklyCsv(forecasts, reportDate, prioritizeUrgentReorders)
                .getBytes(StandardCharsets.UTF_8);
    }

    /**
     * Writes the weekly CSV report to an exact file path, creating parent directories if needed.
     */
    public Path exportWeeklyReportToFile(List<Forecast> forecasts, Path outputFile)
            throws IOException {
        return exportWeeklyReportToFile(forecasts, outputFile, LocalDate.now(), false);
    }

    /**
     * Writes the weekly CSV report to an exact file path with explicit report metadata.
     */
    public Path exportWeeklyReportToFile(
            List<Forecast> forecasts,
            Path outputFile,
            LocalDate reportDate,
            boolean prioritizeUrgentReorders) throws IOException {
        if (outputFile == null) {
            throw new IllegalArgumentException("outputFile must not be null");
        }
        Path parent = outputFile.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        byte[] csvBytes = generateWeeklyCsvBytes(forecasts, reportDate, prioritizeUrgentReorders);
        return Files.write(outputFile, csvBytes);
    }

    /**
     * Writes the weekly CSV report into {@code outputDirectory} using the standard suggested filename.
     */
    public Path exportWeeklyReportToDirectory(
            List<Forecast> forecasts, Path outputDirectory, LocalDate reportDate)
            throws IOException {
        if (outputDirectory == null) {
            throw new IllegalArgumentException("outputDirectory must not be null");
        }
        LocalDate effectiveDate = reportDate != null ? reportDate : LocalDate.now();
        Path targetFile = outputDirectory.resolve(getSuggestedFileName(effectiveDate));
        return exportWeeklyReportToFile(forecasts, targetFile, effectiveDate, true);
    }

    /**
     * Returns the standard download filename for a weekly report.
     */
    public String getSuggestedFileName(LocalDate reportDate) {
        LocalDate effectiveDate = reportDate != null ? reportDate : LocalDate.now();
        return "stocksense_weekly_report_" + effectiveDate + ".csv";
    }

    /**
     * Produces a concise plain-text summary of the weekly forecast batch.
     */
    public String generateWeeklySummary(List<Forecast> forecasts, LocalDate reportDate) {
        LocalDate effectiveDate = reportDate != null ? reportDate : LocalDate.now();
        if (forecasts == null || forecasts.isEmpty()) {
            return String.format(
                    Locale.US,
                    "StockSense Weekly Forecast Summary (%s): 0 products analyzed.",
                    effectiveDate);
        }

        int totalProducts = 0;
        int outOfStockCount = 0;
        int reorderCount = 0;
        int overstockCount = 0;
        int totalOrderUnits = 0;

        for (Forecast forecast : forecasts) {
            if (forecast == null) {
                continue;
            }
            totalProducts++;
            if ("OUT_OF_STOCK".equals(forecast.getStockStatus())) {
                outOfStockCount++;
            }
            if ("OVERSTOCK".equals(forecast.getStockStatus())) {
                overstockCount++;
            }
            if (forecast.isReorderNeeded()) {
                reorderCount++;
                totalOrderUnits += Math.max(0, forecast.getOrderQuantity());
            }
        }

        return String.format(
                Locale.US,
                "StockSense Weekly Forecast Summary (%s): %d products | %d need reorder "
                        + "(%d out of stock, %d total units to buy) | %d overstocked.",
                effectiveDate,
                totalProducts,
                reorderCount,
                outOfStockCount,
                totalOrderUnits,
                overstockCount);
    }

    private List<Forecast> prepareRows(List<Forecast> forecasts, boolean prioritizeUrgentReorders) {
        if (forecasts == null || forecasts.isEmpty()) {
            return Collections.emptyList();
        }
        List<Forecast> copy = new ArrayList<>(forecasts);
        if (prioritizeUrgentReorders) {
            copy.sort(Comparator
                    .comparingInt((Forecast f) -> f == null
                            ? Integer.MAX_VALUE
                            : STATUS_PRIORITY.getOrDefault(f.getStockStatus(), 5))
                    .thenComparingInt(f -> f == null ? Integer.MAX_VALUE : f.getProductId()));
        }
        return copy;
    }

    private void appendRow(StringBuilder sb, String[] columns) {
        for (int i = 0; i < columns.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(escapeCsv(columns[i]));
        }
        sb.append(LINE_SEPARATOR);
    }

    /**
     * Escapes a cell per RFC 4180: quotes fields containing commas, quotes, or line breaks,
     * and doubles embedded double quotes.
     */
    private static String escapeCsv(String value) {
        if (value == null) {
            return "";
        }
        boolean needsQuotes = value.indexOf(',') >= 0
                || value.indexOf('"') >= 0
                || value.indexOf('\n') >= 0
                || value.indexOf('\r') >= 0;
        if (!needsQuotes) {
            return value;
        }
        return '"' + value.replace("\"", "\"\"") + '"';
    }

    /**
     * Neutralizes spreadsheet formula injection on text fields (leading =, +, -, @, tab, CR).
     */
    private static String sanitizeTextCell(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        char first = text.charAt(0);
        if (first == '=' || first == '+' || first == '-' || first == '@'
                || first == '\t' || first == '\r') {
            return "'" + text;
        }
        return text;
    }

    private static String formatDecimal(double value) {
        return String.format(Locale.US, "%.2f", value);
    }
}
