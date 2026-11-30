package model;

public class Supplier {
    private int id;
    private String name;
    private String contact;
    private int leadTimeDays;

    public Supplier() {}

    public Supplier(int id, String name, String contact, int leadTimeDays) {
        this.id = id;
        this.name = name;
        this.contact = contact;
        this.leadTimeDays = leadTimeDays;
    }

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getContact() { return contact; }
    public void setContact(String contact) { this.contact = contact; }
    public int getLeadTimeDays() { return leadTimeDays; }
    public void setLeadTimeDays(int leadTimeDays) { this.leadTimeDays = leadTimeDays; }
}
