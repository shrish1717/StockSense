package model;

public class Sale {
    private int id;
    private int productId;
    private int qtySold;
    private String saleDate;

    public Sale() {}

    public Sale(int id, int productId, int qtySold, String saleDate) {
        this.id = id;
        this.productId = productId;
        this.qtySold = qtySold;
        this.saleDate = saleDate;
    }

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }
    public int getProductId() { return productId; }
    public void setProductId(int productId) { this.productId = productId; }
    public int getQtySold() { return qtySold; }
    public void setQtySold(int qtySold) { this.qtySold = qtySold; }
    public String getSaleDate() { return saleDate; }
    public void setSaleDate(String saleDate) { this.saleDate = saleDate; }
}