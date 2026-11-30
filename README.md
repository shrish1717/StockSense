
# StockSense — Smart Inventory & Demand Forecasting System

A lightweight Java + MySQL + Web application built for small shops to replace manual notebook/spreadsheet tracking with automated stock management, demand forecasting, reorder suggestions, and real-time stock alerts.

---

## Key Features (Explained Simply)

* **1. Centralized Stock & Sales Tracking:** Records every product, supplier, daily sale, and current stock level in one MySQL database so numbers stay updated automatically instead of getting lost in notebooks.
* **2. Demand Forecasting (7-Day & 30-Day):** Looks at past sales history using a simple **Moving Average** method to predict how many units of each item will sell over the next week and next month.
* **3. Smart Reorder Suggestions:** Tells the shopkeeper *when* to place a new order and *how many units* to buy so shelves never go empty:
  * **Reorder Point** = `(Average Daily Sales × Delivery Days) + Safety Stock`
  * **Order Quantity** = `Predicted Demand − Current Stock + Safety Stock`
* **4. Color-Coded Stock Alerts:** Automatically flags inventory risks on the dashboard:
  * 🔴 **Red Alert (Low Stock):** Stock has dropped too low and needs immediate reordering.
  * 🟡 **Yellow Alert (Overstock):** Too much stock is sitting unsold, tying up money or risking expiry.
  * 🟢 **Green (OK):** Stock levels are healthy.
* **5. Live Web Dashboard & Weekly Reports:** Displays KPI summary cards, sales/forecast charts, reorder tables, and a one-click **Weekly Report (CSV)** download on a clean browser interface.

---

## Tech Stack (Restaurant Analogy)

* **Frontend (`web/` — The Waiter):** HTML5, CSS3, Vanilla JavaScript, Chart.js
* **Backend (`src/` — The Chef):** Core Java (JDK + built-in `HttpServer`), `gson.jar`
* **Database (`database/` — The Store Room):** MySQL (`mysql-connector-j.jar`)
* **Forecasting (`ForecastService` — The Recipe):** Moving Average algorithm

---

## Complete Updated Project Structure

```text
StockSense/
├── lib/                        # External .jar libraries
│   ├── mysql-connector-j.jar   # Connects Java to MySQL
│   └── gson.jar                # Converts Java objects to JSON for the website
│
├── database/                   # SQL scripts
│   ├── schema.sql              # CREATE TABLE statements (suppliers, products, sales, alerts)
│   └── sample_data.sql         # INSERT statements with 30 days of historical sales for testing
│
├── src/
│   ├── model/                  # Plain Java data classes
│   │   ├── Product.java
│   │   ├── Sale.java
│   │   ├── Supplier.java
│   │   ├── Forecast.java
│   │   └── Alert.java
│   │
│   ├── dao/                    # Data Access Objects (all MySQL JDBC queries)
│   │   ├── ProductDAO.java
│   │   ├── SaleDAO.java
│   │   ├── SupplierDAO.java
│   │   └── AlertDAO.java
│   │
│   ├── service/                # Core business logic & math
│   │   ├── InventoryService.java   # Add products, update stock on purchase/sale
│   │   ├── ForecastService.java    # 7-day & 30-day moving average, reorder formulas
│   │   ├── AlertService.java       # Triggers Red (Low Stock) & Yellow (Overstock) alerts
│   │   └── ReportService.java      # Generates downloadable weekly CSV reports
│   │
│   ├── controller/             # REST API handlers for website requests
│   │   ├── ProductController.java
│   │   ├── SalesController.java
│   │   └── DashboardController.java
│   │
│   ├── util/                   # Shared helper utilities
│   │   ├── DBConnection.java       # MySQL JDBC connection setup
│   │   └── JsonUtil.java           # Helper for JSON formatting
│   │
│   └── Main.java               # Entry point starting HttpServer on localhost:8080
│
└── web/                        # Frontend website files
    ├── index.html              # Main dashboard (KPIs, charts, alerts, reorder table)
    ├── products.html           # Add and view shop products
    ├── sales.html              # Record daily sales (supports past dates for demo)
    ├── css/
    │   └── style.css           # Styling and Red/Yellow/Green alert badges
    └── js/
        └── script.js           # Fetches API data, draws Chart.js graphs, exports CSV