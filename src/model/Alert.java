package model;

public class Alert {
    private int id;
    private int productId;
    private String type; // "LOW_STOCK" or "OVERSTOCK"
    private String message;
    private String createdAt;

    public Alert() {}

    public Alert(int id, int productId, String type, String message, String createdAt) {
        this.id = id;
        this.productId = productId;
        this.type = type;
        this.message = message;
        this.createdAt = createdAt;
    }

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }
    public int getProductId() { return productId; }
    public void setProductId(int productId) { this.productId = productId; }
    public String getType() { return type; }
    public void setType(String type) { this.type = type; }
    public String getMessage() { return message; }
    public void setMessage(String message) { this.message = message; }
    public String getCreatedAt() { return createdAt; }
    public void setCreatedAt(String createdAt) { this.createdAt = createdAt; }
}