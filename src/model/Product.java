package model;

public class Product {
    private int id;
    private String sku;
    private String name;
    private String category;
    private double price;
    private int currentStock;
    private int minStock;
    private int maxStock;
    private int leadTimeDays;
    private int supplierId;

    public Product() {}

    // Existing 8-argument constructor kept intact so nothing else breaks
    public Product(int id, String name, String category, double price, int currentStock, int minStock, int leadTimeDays, int supplierId) {
        this.id = id;
        this.name = name;
        this.category = category;
        this.price = price;
        this.currentStock = currentStock;
        this.minStock = minStock;
        this.maxStock = 100;
        this.leadTimeDays = leadTimeDays;
        this.supplierId = supplierId;
    }

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }

    public String getSku() { return sku; }
    public void setSku(String sku) { this.sku = sku; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }

    public double getPrice() { return price; }
    public void setPrice(double price) { this.price = price; }

    public int getCurrentStock() { return currentStock; }
    public void setCurrentStock(int currentStock) { this.currentStock = currentStock; }

    public int getMinStock() { return minStock; }
    public void setMinStock(int minStock) { this.minStock = minStock; }

    public int getMaxStock() { return maxStock; }
    public void setMaxStock(int maxStock) { this.maxStock = maxStock; }

    public int getLeadTimeDays() { return leadTimeDays; }
    public void setLeadTimeDays(int leadTimeDays) { this.leadTimeDays = leadTimeDays; }

    public int getSupplierId() { return supplierId; }
    public void setSupplierId(int supplierId) { this.supplierId = supplierId; }
}