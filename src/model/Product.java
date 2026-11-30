package model;

public class Product {
    private int id;
    private String name;
    private String category;
    private double price;
    private int currentStock;
    private int minStock;
    private int leadTimeDays;
    private int supplierId;

    public Product() {}

    public Product(int id, String name, String category, double price, int currentStock, int minStock, int leadTimeDays, int supplierId) {
        this.id = id;
        this.name = name;
        this.category = category;
        this.price = price;
        this.currentStock = currentStock;
        this.minStock = minStock;
        this.leadTimeDays = leadTimeDays;
        this.supplierId = supplierId;
    }

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }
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
    public int getLeadTimeDays() { return leadTimeDays; }
    public void setLeadTimeDays(int leadTimeDays) { this.leadTimeDays = leadTimeDays; }
    public int getSupplierId() { return supplierId; }
    public void setSupplierId(int supplierId) { this.supplierId = supplierId; }
}
