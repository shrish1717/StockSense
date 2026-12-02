/* ==========================================================================
   StockSense — Frontend Application Script (Topic 4)
   Handles live Java backend API requests, interactive Canvas demand charts,
   Red/Yellow/Green status evaluation, products/sales workflows & CSV export.
   ========================================================================== */

(function () {
  "use strict";

  // Allow overriding backend base URL if frontend is hosted on a different port
  const API_BASE = window.STOCKSENSE_API_BASE || "";
  const STORAGE_KEY = "stocksense_preview_v1";

  const state = {
    mode: "connecting", // "live" | "preview"
    products: [],
    suppliers: [],
    sales: [],
    alerts: [],
    dashboardData: null,
    chartSeries: [],
    lastDemandHoverIndex: -1,
    lastBarHoverIndex: -1
  };

  /* ========================================================================
     1. Utilities & Status Logic (Red / Yellow / Green)
     ======================================================================== */

  function formatCurrency(value) {
    const num = Number(value) || 0;
    return "₹" + num.toLocaleString("en-IN", { minimumFractionDigits: 2, maximumFractionDigits: 2 });
  }

  function todayIso() {
    const d = new Date();
    const tzOffset = d.getTimezoneOffset() * 60000;
    return new Date(d.getTime() - tzOffset).toISOString().slice(0, 10);
  }

  function shiftDateIso(daysAgo) {
    const d = new Date();
    d.setDate(d.getDate() - daysAgo);
    const tzOffset = d.getTimezoneOffset() * 60000;
    return new Date(d.getTime() - tzOffset).toISOString().slice(0, 10);
  }

  function escapeHtml(str) {
    return String(str ?? "")
      .replace(/&/g, "&amp;")
      .replace(/</g, "&lt;")
      .replace(/>/g, "&gt;")
      .replace(/"/g, "&quot;")
      .replace(/'/g, "&#39;");
  }

  // Normalize product objects from varying Java field naming conventions
  function normalizeProduct(raw) {
    const id = raw.id ?? raw.productId;
    const stock = Number(raw.stock ?? raw.stockQuantity ?? raw.quantity ?? raw.currentStock ?? 0);
    const reorderPoint = Number(raw.reorderPoint ?? raw.minStock ?? raw.reorderLevel ?? 10);
    const maxStock = Number(raw.maxStock ?? raw.maxCapacity ?? raw.overstockThreshold ?? Math.max(reorderPoint * 4, 100));
    const unitPrice = Number(raw.unitPrice ?? raw.price ?? 0);
    const forecast7d = Number(raw.forecast7d ?? raw.weeklyForecast ?? raw.predictedDemand ?? 0);
    const status = raw.status ? String(raw.status).toUpperCase() : computeStockStatus(stock, reorderPoint, maxStock);

    const supplierId = raw.supplierId ?? raw.supplier?.id ?? null;
    const matchedSupplier = state.suppliers.find((s) => String(s.id ?? s.supplierId) === String(supplierId));

    return {
      id,
      sku: raw.sku || `SKU-${id}`,
      name: raw.name || raw.productName || "Unnamed Product",
      category: raw.category || "General",
      unitPrice,
      stock,
      reorderPoint,
      maxStock,
      supplierId,
      supplierName: raw.supplierName || raw.supplier?.name || matchedSupplier?.name || "Local Supplier",
      forecast7d,
      status
    };
  }

  function normalizeSale(raw) {
    const productId = raw.productId ?? raw.product?.id;
    const qty = Number(raw.qtySold ?? raw.quantity ?? raw.quantitySold ?? raw.qty ?? 0);
    const matchedProd = state.products.find((p) => String(p.id) === String(productId));
    const unitPrice = Number(raw.unitPrice ?? raw.price ?? matchedProd?.unitPrice ?? 0);
    const totalAmount = Number(raw.totalAmount ?? raw.total ?? qty * unitPrice);
    return {
      id: raw.id ?? raw.saleId,
      productId,
      productName: raw.productName ?? raw.product?.name ?? matchedProd?.name ?? `Product #${productId}`,
      quantity: qty,
      unitPrice,
      totalAmount,
      saleDate: String(raw.saleDate ?? raw.date ?? todayIso()).slice(0, 10),
      note: raw.note ?? raw.notes ?? ""
    };
  }

  function normalizeAlert(raw) {
    const severityRaw = String(raw.severity ?? raw.level ?? raw.status ?? "").toUpperCase();
    const typeRaw = String(raw.type ?? raw.alertType ?? "").toUpperCase();
    let severity = "YELLOW";
    if (severityRaw === "RED" || severityRaw === "CRITICAL" || severityRaw === "HIGH") {
      severity = "RED";
    } else if (severityRaw === "GREEN" || severityRaw === "OK") {
      severity = "GREEN";
    } else if (severityRaw === "YELLOW" || severityRaw === "WARNING" || severityRaw === "MEDIUM") {
      severity = "YELLOW";
    } else if (typeRaw.includes("OUT") || typeRaw.includes("CRITICAL")) {
      severity = "RED";
    }

    return {
      id: raw.id ?? raw.alertId ?? `${raw.productId}-${typeRaw}`,
      productId: raw.productId,
      productName: raw.productName || "Product",
      type: typeRaw || "LOW_STOCK",
      severity,
      message: raw.message || raw.description || "Stock level needs attention",
      currentStock: Number(raw.currentStock ?? raw.stock ?? 0),
      threshold: Number(raw.threshold ?? raw.reorderPoint ?? 0),
      createdAt: raw.createdAt || todayIso()
    };
  }

  /**
   * Status Classification:
   * - RED: Out of stock or at/below reorder point
   * - YELLOW: Within 35% buffer above reorder point OR above maxStock (overstock)
   * - GREEN: Healthy optimal range
   */
  function computeStockStatus(stock, reorderPoint, maxStock) {
    if (stock <= 0 || stock <= reorderPoint) return "RED";
    if (stock <= Math.ceil(reorderPoint * 1.35) || (maxStock > 0 && stock > maxStock)) return "YELLOW";
    return "GREEN";
  }

  function statusLabel(status, stock, maxStock) {
    if (status === "RED") return stock <= 0 ? "Out of Stock" : "Critical Low";
    if (status === "YELLOW") return maxStock > 0 && stock > maxStock ? "Overstock" : "Reorder Soon";
    return "Healthy";
  }

  function statusClass(status) {
    if (status === "RED") return "status-red";
    if (status === "YELLOW") return "status-yellow";
    return "status-green";
  }

  function showToast(message, tone = "green") {
    const container = document.getElementById("toastContainer");
    if (!container) return;
    const toast = document.createElement("div");
    toast.className = `toast toast-${tone}`;
    toast.textContent = message;
    container.appendChild(toast);
    setTimeout(() => {
      toast.remove();
    }, 3800);
  }

  /* ========================================================================
     2. Sample / Preview Store (Fallback when Java backend isn't running yet)
     ======================================================================== */

  function createSeedPreviewData() {
    const suppliers = [
      { id: 1, name: "FreshDairy Distributors", contact: "9876543210" },
      { id: 2, name: "Sunrise Bakeries", contact: "9811223344" },
      { id: 3, name: "Apex Beverages Co.", contact: "9822334455" },
      { id: 4, name: "Harvest Grains Ltd.", contact: "9833445566" }
    ];

    const products = [
      { id: 1, sku: "DRY-101", name: "Organic Whole Milk 1L", category: "Dairy", unitPrice: 68, stock: 12, reorderPoint: 20, maxStock: 100, supplierId: 1, supplierName: "FreshDairy Distributors" },
      { id: 2, sku: "BAK-204", name: "Multigrain Loaf 400g", category: "Bakery", unitPrice: 55, stock: 24, reorderPoint: 18, maxStock: 80, supplierId: 2, supplierName: "Sunrise Bakeries" },
      { id: 3, sku: "BEV-309", name: "Arabica Roast Coffee 250g", category: "Beverages", unitPrice: 320, stock: 54, reorderPoint: 15, maxStock: 90, supplierId: 3, supplierName: "Apex Beverages Co." },
      { id: 4, sku: "GRN-402", name: "Basmati Rice 5kg", category: "Grains & Staples", unitPrice: 490, stock: 8, reorderPoint: 12, maxStock: 75, supplierId: 4, supplierName: "Harvest Grains Ltd." },
      { id: 5, sku: "SNK-510", name: "Salted Almonds 200g", category: "Snacks", unitPrice: 245, stock: 138, reorderPoint: 15, maxStock: 110, supplierId: 4, supplierName: "Harvest Grains Ltd." },
      { id: 6, sku: "DRY-115", name: "Greek Yogurt Cup 150g", category: "Dairy", unitPrice: 45, stock: 64, reorderPoint: 25, maxStock: 120, supplierId: 1, supplierName: "FreshDairy Distributors" },
      { id: 7, sku: "BEV-322", name: "Green Tea Bags (25s)", category: "Beverages", unitPrice: 140, stock: 0, reorderPoint: 15, maxStock: 80, supplierId: 3, supplierName: "Apex Beverages Co." },
      { id: 8, sku: "HHD-601", name: "Dishwash Liquid 500ml", category: "Household", unitPrice: 115, stock: 42, reorderPoint: 18, maxStock: 90, supplierId: 3, supplierName: "Apex Beverages Co." }
    ];

    // Generate 30 days of realistic historical sales for charts and moving-average forecasts
    const sales = [];
    let saleId = 1;
    const dailyPattern = [
      { productId: 1, base: 11 },
      { productId: 2, base: 8 },
      { productId: 3, base: 4 },
      { productId: 4, base: 3 },
      { productId: 5, base: 2 },
      { productId: 6, base: 9 },
      { productId: 7, base: 5 },
      { productId: 8, base: 4 }
    ];

    for (let daysAgo = 29; daysAgo >= 0; daysAgo--) {
      const dateStr = shiftDateIso(daysAgo);
      dailyPattern.forEach((p, idx) => {
        const prod = products.find((item) => item.id === p.productId);
        // deterministic gentle wave + weekend bump
        const wave = ((daysAgo + idx) % 3) - 1;
        const qty = Math.max(1, p.base + wave + (daysAgo % 7 === 0 ? 2 : 0));
        if (daysAgo === 0 && p.productId === 7) return; // out of stock today
        sales.push({
          id: saleId++,
          productId: prod.id,
          productName: prod.name,
          quantity: qty,
          unitPrice: prod.unitPrice,
          totalAmount: qty * prod.unitPrice,
          saleDate: dateStr,
          note: daysAgo === 0 ? "Morning counter POS" : "Daily POS batch"
        });
      });
    }

    return { suppliers, products, sales };
  }

  function loadPreviewStore() {
    try {
      const raw = localStorage.getItem(STORAGE_KEY);
      if (raw) {
        const parsed = JSON.parse(raw);
        if (parsed && Array.isArray(parsed.products) && Array.isArray(parsed.sales)) {
          return parsed;
        }
      }
    } catch (_) {
      // ignore storage issues
    }
    const seed = createSeedPreviewData();
    savePreviewStore(seed);
    return seed;
  }

  function savePreviewStore(store) {
    try {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(store));
    } catch (_) {
      // ignore quota errors
    }
  }

  function buildPreviewAlerts(products) {
    const alerts = [];
    products.forEach((p) => {
      if (p.stock <= 0) {
        alerts.push({
          id: `out-${p.id}`,
          productId: p.id,
          productName: p.name,
          type: "OUT_OF_STOCK",
          severity: "RED",
          message: `Out of stock! Immediate reorder from ${p.supplierName}.`,
          currentStock: p.stock,
          threshold: p.reorderPoint,
          createdAt: todayIso()
        });
      } else if (p.stock <= p.reorderPoint) {
        alerts.push({
          id: `low-${p.id}`,
          productId: p.id,
          productName: p.name,
          type: "LOW_STOCK",
          severity: "RED",
          message: `Stock (${p.stock}) is at or below reorder point (${p.reorderPoint}).`,
          currentStock: p.stock,
          threshold: p.reorderPoint,
          createdAt: todayIso()
        });
      } else if (p.stock <= Math.ceil(p.reorderPoint * 1.35)) {
        alerts.push({
          id: `warn-${p.id}`,
          productId: p.id,
          productName: p.name,
          type: "APPROACHING_REORDER",
          severity: "YELLOW",
          message: `Stock (${p.stock}) is nearing reorder point (${p.reorderPoint}).`,
          currentStock: p.stock,
          threshold: p.reorderPoint,
          createdAt: todayIso()
        });
      } else if (p.maxStock > 0 && p.stock > p.maxStock) {
        alerts.push({
          id: `over-${p.id}`,
          productId: p.id,
          productName: p.name,
          type: "OVERSTOCK",
          severity: "YELLOW",
          message: `Overstock warning: ${p.stock} units exceeds max capacity (${p.maxStock}).`,
          currentStock: p.stock,
          threshold: p.maxStock,
          createdAt: todayIso()
        });
      }
    });

    const rank = { RED: 0, YELLOW: 1, GREEN: 2 };
    alerts.sort((a, b) => rank[a.severity] - rank[b.severity]);
    return alerts;
  }

  // Compute 7-day moving average series + 7-day forecast per product from sales history
  function computeChartSeriesFromSales(sales, productIdFilter, days) {
    const filteredSales =
      productIdFilter && productIdFilter !== "all"
        ? sales.filter((s) => String(s.productId) === String(productIdFilter))
        : sales;

    const dailyMap = new Map();
    for (let i = days - 1; i >= 0; i--) {
      dailyMap.set(shiftDateIso(i), 0);
    }

    // Also build a longer lookback map for moving average calculation
    const lookbackMap = new Map();
    for (let i = days + 7; i >= 0; i--) {
      lookbackMap.set(shiftDateIso(i), 0);
    }

    filteredSales.forEach((s) => {
      const d = s.saleDate;
      if (dailyMap.has(d)) {
        dailyMap.set(d, dailyMap.get(d) + s.quantity);
      }
      if (lookbackMap.has(d)) {
        lookbackMap.set(d, lookbackMap.get(d) + s.quantity);
      }
    });

    const dates = Array.from(dailyMap.keys());
    return dates.map((dateStr) => {
      const actual = dailyMap.get(dateStr) || 0;
      // 7-day trailing moving average ending at dateStr
      const baseDate = new Date(dateStr + "T00:00:00");
      let sum = 0;
      let count = 0;
      for (let k = 0; k < 7; k++) {
        const d = new Date(baseDate);
        d.setDate(d.getDate() - k);
        const key = d.toISOString().slice(0, 10);
        if (lookbackMap.has(key)) {
          sum += lookbackMap.get(key);
          count++;
        }
      }
      const forecast = count > 0 ? Number((sum / count).toFixed(1)) : actual;
      return {
        date: dateStr,
        label: dateStr.slice(5), // MM-DD
        actual,
        forecast
      };
    });
  }

  function computeProduct7DayForecast(sales, productId) {
    const cutoff = shiftDateIso(6);
    const weekUnits = sales
      .filter((s) => String(s.productId) === String(productId) && s.saleDate >= cutoff)
      .reduce((acc, s) => acc + s.quantity, 0);
    return Math.round(weekUnits);
  }

  /* ========================================================================
     3. API Client (Live Java Backend + Automatic Preview Mode Fallback)
     ======================================================================== */

  async function apiFetchJson(path, options = {}) {
    const controller = new AbortController();
    const timeoutId = setTimeout(() => controller.abort(), 3500);
    try {
      const res = await fetch(`${API_BASE}${path}`, {
        ...options,
        headers: {
          "Content-Type": "application/json",
          ...(options.headers || {})
        },
        signal: controller.signal
      });
      if (!res.ok) {
        const errText = await res.text().catch(() => "");
        throw new Error(errText || `HTTP ${res.status}`);
      }
      const text = await res.text();
      return text ? JSON.parse(text) : {};
    } finally {
      clearTimeout(timeoutId);
    }
  }

  function setConnectionMode(mode) {
    state.mode = mode;
    const dot = document.getElementById("connectionDot");
    const title = document.getElementById("connectionTitle");
    const sub = document.getElementById("connectionSub");
    const banner = document.getElementById("modeBanner");
    const originText = document.getElementById("apiOriginText");
    const resetBtn = document.getElementById("resetDemoBtn");

    if (dot) {
      dot.classList.remove("online", "preview");
      dot.classList.add(mode === "live" ? "online" : "preview");
    }
    if (title) {
      title.textContent = mode === "live" ? "Backend Connected" : "Preview Mode";
    }
    if (sub) {
      sub.textContent = mode === "live" ? "Live Java & MySQL API" : "Using local sample data";
    }
    if (banner) {
      banner.hidden = mode === "live";
      banner.style.display = mode === "live" ? "none" : "flex";
    } 
    if (originText) {
      originText.textContent = API_BASE || window.location.origin || "http://localhost:8080";
    }
    if (resetBtn) {
      resetBtn.hidden = mode === "live";
    }
  }

  async function loadAllData() {
    try {
      // Primary live fetch from Java backend endpoints
      const [dashboardPayload, productsPayload, salesPayload, suppliersPayload] = await Promise.all([
        apiFetchJson("/api/dashboard"),
        apiFetchJson("/api/products").catch(() => null),
        apiFetchJson("/api/sales").catch(() => null),
        apiFetchJson("/api/suppliers").catch(() => null)
      ]);

      setConnectionMode("live");

      const rawProducts = Array.isArray(productsPayload)
        ? productsPayload
        : productsPayload?.products || dashboardPayload?.products || [];

      const rawSales = Array.isArray(salesPayload)
        ? salesPayload
        : salesPayload?.sales || dashboardPayload?.recentSales || [];

      const rawAlerts = Array.isArray(dashboardPayload?.alerts) ? dashboardPayload.alerts : [];

      state.suppliers = Array.isArray(suppliersPayload)
     ? suppliersPayload
     : suppliersPayload?.suppliers || dashboardPayload?.suppliers || [];
      state.products = rawProducts.map(normalizeProduct);
      state.sales = rawSales.map(normalizeSale);
      state.alerts = rawAlerts.map(normalizeAlert);
      state.dashboardData = dashboardPayload;
      state.chartSeries = Array.isArray(dashboardPayload?.demandChart)
        ? dashboardPayload.demandChart
        : computeChartSeriesFromSales(state.sales, "all", 14);
    } catch (_) {
      // Fallback gracefully to interactive preview data
      setConnectionMode("preview");
      const store = loadPreviewStore();
      state.suppliers = store.suppliers;
      state.sales = store.sales.map(normalizeSale);
      state.products = store.products.map((p) => {
        const norm = normalizeProduct(p);
        norm.forecast7d = computeProduct7DayForecast(state.sales, norm.id);
        return norm;
      });
      state.alerts = buildPreviewAlerts(state.products);
      state.dashboardData = null;
      state.chartSeries = computeChartSeriesFromSales(state.sales, "all", 14);
    }
  }

  async function createProduct(payload) {
    if (state.mode === "live") {
      // Send fields matching StockSense model.Product (price, currentStock, minStock, leadTimeDays, supplierId)
      const backendPayload = {
        sku: payload.sku,
        name: payload.name,
        category: payload.category,
        price: Number(payload.unitPrice),
        currentStock: Number(payload.stock),
        minStock: Number(payload.reorderPoint),
        maxStock: Number(payload.maxStock || 100),
        leadTimeDays: Number(payload.leadTimeDays || 3),
        supplierId: Number(payload.supplierId || 1)
      };
      const created = await apiFetchJson("/api/products", {
        method: "POST",
        body: JSON.stringify(backendPayload)
      });
      return normalizeProduct(created);
    }

    const store = loadPreviewStore();
    const nextId = store.products.reduce((max, p) => Math.max(max, Number(p.id) || 0), 0) + 1;
    const supplier = store.suppliers.find((s) => String(s.id) === String(payload.supplierId));
    const newProd = {
      id: nextId,
      sku: payload.sku,
      name: payload.name,
      category: payload.category,
      unitPrice: Number(payload.unitPrice),
      stock: Number(payload.stock),
      reorderPoint: Number(payload.reorderPoint),
      maxStock: Number(payload.maxStock),
      leadTimeDays: Number(payload.leadTimeDays || 3),
      supplierId: payload.supplierId ? Number(payload.supplierId) : null,
      supplierName: supplier ? supplier.name : "Local Supplier"
    };
    store.products.unshift(newProd);
    savePreviewStore(store);
    return normalizeProduct(newProd);
  }

  async function restockProduct(productId, addQty) {
    if (state.mode === "live") {
      await apiFetchJson(`/api/dashboard/restock`, {
        method: "POST",
        body: JSON.stringify({ productId: Number(productId), quantity: Number(addQty) })
      });
      return;
    }

    const store = loadPreviewStore();
    const target = store.products.find((p) => String(p.id) === String(productId));
    if (!target) throw new Error("Product not found");
    target.stock = Number(target.stock) + Number(addQty);
    savePreviewStore(store);
  }

  async function deleteProduct(productId) {
    if (state.mode === "live") {
      await apiFetchJson(`/api/products/${productId}`, { method: "DELETE" });
      return;
    }

    const store = loadPreviewStore();
    store.products = store.products.filter((p) => String(p.id) !== String(productId));
    savePreviewStore(store);
  }

  async function recordSale(payload) {
    if (state.mode === "live") {
      // Send fields matching StockSense model.Sale (productId, qtySold, saleDate)
      const backendPayload = {
        productId: Number(payload.productId),
        qtySold: Number(payload.quantity),
        saleDate: payload.saleDate
      };
      const created = await apiFetchJson("/api/sales", {
        method: "POST",
        body: JSON.stringify(backendPayload)
      });
      return normalizeSale(created);
    }

    const store = loadPreviewStore();
    const prod = store.products.find((p) => String(p.id) === String(payload.productId));
    if (!prod) throw new Error("Selected product not found.");
    if (payload.quantity > prod.stock) {
      throw new Error(`Insufficient stock: only ${prod.stock} units available.`);
    }

    prod.stock -= Number(payload.quantity);
    const nextSaleId = store.sales.reduce((max, s) => Math.max(max, Number(s.id) || 0), 0) + 1;
    const saleRecord = {
      id: nextSaleId,
      productId: prod.id,
      productName: prod.name,
      quantity: Number(payload.quantity),
      unitPrice: Number(prod.unitPrice),
      totalAmount: Number(payload.quantity) * Number(prod.unitPrice),
      saleDate: payload.saleDate,
      note: payload.note || ""
    };
    store.sales.push(saleRecord);
    savePreviewStore(store);
    return normalizeSale(saleRecord);
  }

  /* ========================================================================
     4. Weekly CSV Report Download
     ======================================================================== */

  async function triggerWeeklyReportDownload() {
    const filename = `stocksense_weekly_report_${todayIso()}.csv`;

    if (state.mode === "live") {
      try {
        const res = await fetch(`${API_BASE}/api/dashboard/report`);
        if (res.ok) {
          const blob = await res.blob();
          downloadBlob(blob, filename);
          showToast("Weekly CSV report downloaded from Java backend.", "green");
          return;
        }
      } catch (_) {
        // fallback below
      }
    }

    // Generate CSV from active inventory & forecast dataset
    const cutoff = shiftDateIso(6);
    const headers = [
      "Product ID",
      "SKU",
      "Product Name",
      "Category",
      "Supplier",
      "Current Stock",
      "Reorder Point",
      "Max Capacity",
      "7-Day Units Sold",
      "7-Day Revenue (INR)",
      "7-Day Forecast",
      "Stock Status"
    ];

    const rows = state.products.map((p) => {
      const prodSales = state.sales.filter(
        (s) => String(s.productId) === String(p.id) && s.saleDate >= cutoff
      );
      const sold7d = prodSales.reduce((acc, s) => acc + s.quantity, 0);
      const rev7d = prodSales.reduce((acc, s) => acc + s.totalAmount, 0).toFixed(2);
      const forecast = p.forecast7d || sold7d;
      const label = statusLabel(p.status, p.stock, p.maxStock);

      return [
        p.id,
        p.sku,
        p.name,
        p.category,
        p.supplierName,
        p.stock,
        p.reorderPoint,
        p.maxStock,
        sold7d,
        rev7d,
        forecast,
        `${p.status} (${label})`
      ];
    });

    const csvLines = [headers, ...rows]
      .map((row) =>
        row
          .map((cell) => {
            const text = String(cell ?? "");
            return /[",\n]/.test(text) ? `"${text.replace(/"/g, '""')}"` : text;
          })
          .join(",")
      )
      .join("\r\n");

    const blob = new Blob([csvLines], { type: "text/csv;charset=utf-8;" });
    downloadBlob(blob, filename);
    showToast("Weekly CSV report downloaded.", "green");
  }

  function downloadBlob(blob, filename) {
    const url = URL.createObjectURL(blob);
    const a = document.createElement("a");
    a.href = url;
    a.download = filename;
    document.body.appendChild(a);
    a.click();
    a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  }

  /* ========================================================================
     5. High-DPI Pure Canvas Charts (Zero External Dependencies)
     ======================================================================== */

  function setupCanvas(canvas, cssHeight) {
    const rect = canvas.parentElement.getBoundingClientRect();
    const width = Math.max(260, Math.floor(rect.width));
    const height = cssHeight;
    const dpr = window.devicePixelRatio || 1;
    canvas.width = width * dpr;
    canvas.height = height * dpr;
    canvas.style.width = `${width}px`;
    canvas.style.height = `${height}px`;
    const ctx = canvas.getContext("2d");
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    return { ctx, width, height };
  }

  function drawDemandChart(series, reorderThreshold = null) {
    const canvas = document.getElementById("demandChart");
    if (!canvas) return;

    const { ctx, width, height } = setupCanvas(canvas, 280);
    ctx.clearRect(0, 0, width, height);

    if (!series || series.length === 0) {
      ctx.fillStyle = "#64748b";
      ctx.font = "13px sans-serif";
      ctx.textAlign = "center";
      ctx.fillText("No sales data available for this timeframe.", width / 2, height / 2);
      return;
    }

    const pad = { top: 20, right: 20, bottom: 34, left: 44 };
    const plotW = width - pad.left - pad.right;
    const plotH = height - pad.top - pad.bottom;

    const maxSeriesVal = Math.max(
      ...series.map((d) => Math.max(d.actual, d.forecast)),
      reorderThreshold || 0,
      5
    );
    const yMax = Math.ceil(maxSeriesVal * 1.18);

    // Horizontal grid lines & Y labels
    ctx.font = "11px sans-serif";
    ctx.textAlign = "right";
    ctx.textBaseline = "middle";
    const ticks = 4;
    for (let i = 0; i <= ticks; i++) {
      const val = Math.round((yMax / ticks) * i);
      const y = pad.top + plotH - (val / yMax) * plotH;
      ctx.strokeStyle = "#e2e8f0";
      ctx.lineWidth = 1;
      ctx.beginPath();
      ctx.moveTo(pad.left, y);
      ctx.lineTo(pad.left + plotW, y);
      ctx.stroke();

      ctx.fillStyle = "#64748b";
      ctx.fillText(String(val), pad.left - 8, y);
    }

    const stepX = series.length > 1 ? plotW / (series.length - 1) : plotW;
    const pointsActual = series.map((d, idx) => ({
      x: pad.left + idx * stepX,
      y: pad.top + plotH - (d.actual / yMax) * plotH,
      data: d
    }));
    const pointsForecast = series.map((d, idx) => ({
      x: pad.left + idx * stepX,
      y: pad.top + plotH - (d.forecast / yMax) * plotH,
      data: d
    }));

    // Subtle area fill under actual demand
    ctx.beginPath();
    pointsActual.forEach((pt, idx) => {
      if (idx === 0) ctx.moveTo(pt.x, pt.y);
      else ctx.lineTo(pt.x, pt.y);
    });
    ctx.lineTo(pointsActual[pointsActual.length - 1].x, pad.top + plotH);
    ctx.lineTo(pointsActual[0].x, pad.top + plotH);
    ctx.closePath();
    const grad = ctx.createLinearGradient(0, pad.top, 0, pad.top + plotH);
    grad.addColorStop(0, "rgba(37, 99, 235, 0.16)");
    grad.addColorStop(1, "rgba(37, 99, 235, 0.0)");
    ctx.fillStyle = grad;
    ctx.fill();

    // Optional Reorder Point Threshold line (Red dashed)
    if (reorderThreshold !== null && reorderThreshold > 0) {
      const ry = pad.top + plotH - (reorderThreshold / yMax) * plotH;
      ctx.save();
      ctx.setLineDash([5, 5]);
      ctx.strokeStyle = "#dc2626";
      ctx.lineWidth = 1.5;
      ctx.beginPath();
      ctx.moveTo(pad.left, ry);
      ctx.lineTo(pad.left + plotW, ry);
      ctx.stroke();
      ctx.restore();
    }

    // Forecast line (Green dashed)
    ctx.save();
    ctx.setLineDash([6, 4]);
    ctx.strokeStyle = "#16a34a";
    ctx.lineWidth = 2.2;
    ctx.beginPath();
    pointsForecast.forEach((pt, idx) => {
      if (idx === 0) ctx.moveTo(pt.x, pt.y);
      else ctx.lineTo(pt.x, pt.y);
    });
    ctx.stroke();
    ctx.restore();

    // Actual demand line (Solid blue)
    ctx.strokeStyle = "#2563eb";
    ctx.lineWidth = 2.5;
    ctx.beginPath();
    pointsActual.forEach((pt, idx) => {
      if (idx === 0) ctx.moveTo(pt.x, pt.y);
      else ctx.lineTo(pt.x, pt.y);
    });
    ctx.stroke();

    // Data points & X-axis labels
    const labelEvery = series.length > 16 ? 4 : series.length > 10 ? 2 : 1;
    ctx.textAlign = "center";
    ctx.textBaseline = "top";
    pointsActual.forEach((pt, idx) => {
      if (idx % labelEvery === 0 || idx === series.length - 1) {
        ctx.fillStyle = "#64748b";
        ctx.font = "11px sans-serif";
        ctx.fillText(pt.data.label, pt.x, pad.top + plotH + 10);
      }

      ctx.fillStyle = "#ffffff";
      ctx.strokeStyle = "#2563eb";
      ctx.lineWidth = 2;
      ctx.beginPath();
      ctx.arc(pt.x, pt.y, idx === state.lastDemandHoverIndex ? 5 : 3.2, 0, Math.PI * 2);
      ctx.fill();
      ctx.stroke();
    });

    // Hover vertical guide & tooltip
    if (state.lastDemandHoverIndex >= 0 && state.lastDemandHoverIndex < pointsActual.length) {
      const activePt = pointsActual[state.lastDemandHoverIndex];
      const fPt = pointsForecast[state.lastDemandHoverIndex];

      ctx.save();
      ctx.strokeStyle = "#94a3b8";
      ctx.lineWidth = 1;
      ctx.setLineDash([3, 3]);
      ctx.beginPath();
      ctx.moveTo(activePt.x, pad.top);
      ctx.lineTo(activePt.x, pad.top + plotH);
      ctx.stroke();
      ctx.restore();

      const tipW = 152;
      const tipH = 54;
      const tipX = activePt.x + tipW + 14 > width ? activePt.x - tipW - 10 : activePt.x + 10;
      const tipY = Math.max(pad.top, Math.min(activePt.y - 20, pad.top + plotH - tipH));

      ctx.fillStyle = "rgba(15, 23, 42, 0.92)";
      roundRect(ctx, tipX, tipY, tipW, tipH, 6);
      ctx.fill();

      ctx.fillStyle = "#f8fafc";
      ctx.font = "bold 11.5px sans-serif";
      ctx.textAlign = "left";
      ctx.textBaseline = "top";
      ctx.fillText(activePt.data.date, tipX + 10, tipY + 8);
      ctx.font = "11px sans-serif";
      ctx.fillStyle = "#93c5fd";
      ctx.fillText(`Actual: ${activePt.data.actual} units`, tipX + 10, tipY + 24);
      ctx.fillStyle = "#86efac";
      ctx.fillText(`Forecast: ${fPt.data.forecast} units`, tipX + 10, tipY + 38);
    }

    // Legend below chart
    const legendEl = document.getElementById("demandChartLegend");
    if (legendEl) {
      legendEl.innerHTML = `
        <span class="chart-legend-item">
          <span class="legend-swatch" style="background:#2563eb;"></span>
          Actual Daily Demand
        </span>
        <span class="chart-legend-item">
          <span class="legend-swatch dashed" style="border-color:#16a34a;"></span>
          7-Day Moving Avg Forecast
        </span>
        ${
          reorderThreshold !== null && reorderThreshold > 0
            ? `<span class="chart-legend-item">
                 <span class="legend-swatch dashed" style="border-color:#dc2626;"></span>
                 Product Reorder Point (${reorderThreshold} units)
               </span>`
            : ""
        }
      `;
    }

    // Attach interactive hover listener once
    if (!canvas.dataset.hoverBound) {
      canvas.dataset.hoverBound = "1";
      canvas.addEventListener("mousemove", (evt) => {
        const rect = canvas.getBoundingClientRect();
        const mx = evt.clientX - rect.left;
        const currSeries = state.chartSeries || [];
        if (currSeries.length === 0) return;
        const pW = rect.width - 64;
        const sX = currSeries.length > 1 ? pW / (currSeries.length - 1) : pW;
        const idx = Math.max(0, Math.min(currSeries.length - 1, Math.round((mx - 44) / sX)));
        if (idx !== state.lastDemandHoverIndex) {
          state.lastDemandHoverIndex = idx;
          renderDemandChartFromControls();
        }
      });
      canvas.addEventListener("mouseleave", () => {
        state.lastDemandHoverIndex = -1;
        renderDemandChartFromControls();
      });
    }
  }

  function drawHealthDonutChart(counts) {
    const canvas = document.getElementById("healthDonutChart");
    if (!canvas) return;

    const { ctx, width, height } = setupCanvas(canvas, 230);
    ctx.clearRect(0, 0, width, height);

    const total = counts.green + counts.yellow + counts.red;
    const cx = width / 2;
    const cy = height / 2;
    const outerR = Math.min(width, height) * 0.39;
    const innerR = outerR * 0.62;

    if (total === 0) {
      ctx.strokeStyle = "#e2e8f0";
      ctx.lineWidth = outerR - innerR;
      ctx.beginPath();
      ctx.arc(cx, cy, (outerR + innerR) / 2, 0, Math.PI * 2);
      ctx.stroke();
    } else {
      const slices = [
        { count: counts.green, color: "#16a34a" },
        { count: counts.yellow, color: "#eab308" },
        { count: counts.red, color: "#dc2626" }
      ];

      let startAngle = -Math.PI / 2;
      slices.forEach((slice) => {
        if (slice.count <= 0) return;
        const angle = (slice.count / total) * Math.PI * 2;
        ctx.beginPath();
        ctx.arc(cx, cy, outerR, startAngle, startAngle + angle);
        ctx.arc(cx, cy, innerR, startAngle + angle, startAngle, true);
        ctx.closePath();
        ctx.fillStyle = slice.color;
        ctx.fill();
        startAngle += angle;
      });
    }

    // Center total text
    ctx.fillStyle = "#0f172a";
    ctx.font = "bold 26px sans-serif";
    ctx.textAlign = "center";
    ctx.textBaseline = "middle";
    ctx.fillText(String(total), cx, cy - 8);

    ctx.fillStyle = "#64748b";
    ctx.font = "12px sans-serif";
    ctx.fillText("Total SKUs", cx, cy + 14);

    const breakdownEl = document.getElementById("healthBreakdownList");
    if (breakdownEl) {
      const pct = (n) => (total > 0 ? Math.round((n / total) * 100) : 0);
      breakdownEl.innerHTML = `
        <div class="breakdown-row">
          <span class="status-pill status-green">Green · Healthy</span>
          <strong>${counts.green} SKUs (${pct(counts.green)}%)</strong>
        </div>
        <div class="breakdown-row">
          <span class="status-pill status-yellow">Yellow · Warning</span>
          <strong>${counts.yellow} SKUs (${pct(counts.yellow)}%)</strong>
        </div>
        <div class="breakdown-row">
          <span class="status-pill status-red">Red · Critical</span>
          <strong>${counts.red} SKUs (${pct(counts.red)}%)</strong>
        </div>
      `;
    }
  }

  function drawSalesBarChart(dailyBars) {
    const canvas = document.getElementById("salesBarChart");
    if (!canvas) return;

    const { ctx, width, height } = setupCanvas(canvas, 210);
    ctx.clearRect(0, 0, width, height);

    if (!dailyBars || dailyBars.length === 0) return;

    const pad = { top: 22, right: 16, bottom: 30, left: 40 };
    const plotW = width - pad.left - pad.right;
    const plotH = height - pad.top - pad.bottom;

    const maxVal = Math.max(...dailyBars.map((b) => b.units), 5);
    const yMax = Math.ceil(maxVal * 1.15);

    ctx.font = "11px sans-serif";
    ctx.textAlign = "right";
    ctx.textBaseline = "middle";
    for (let i = 0; i <= 3; i++) {
      const val = Math.round((yMax / 3) * i);
      const y = pad.top + plotH - (val / yMax) * plotH;
      ctx.strokeStyle = "#e2e8f0";
      ctx.beginPath();
      ctx.moveTo(pad.left, y);
      ctx.lineTo(pad.left + plotW, y);
      ctx.stroke();
      ctx.fillStyle = "#64748b";
      ctx.fillText(String(val), pad.left - 8, y);
    }

    const slotW = plotW / dailyBars.length;
    const barW = Math.min(38, slotW * 0.58);

    dailyBars.forEach((bar, idx) => {
      const barH = (bar.units / yMax) * plotH;
      const x = pad.left + idx * slotW + (slotW - barW) / 2;
      const y = pad.top + plotH - barH;

      ctx.fillStyle = idx === dailyBars.length - 1 ? "#16a34a" : "#2563eb";
      roundRect(ctx, x, y, barW, barH, 4);
      ctx.fill();

      ctx.fillStyle = "#0f172a";
      ctx.font = "bold 11px sans-serif";
      ctx.textAlign = "center";
      ctx.textBaseline = "bottom";
      ctx.fillText(String(bar.units), x + barW / 2, y - 4);

      ctx.fillStyle = "#64748b";
      ctx.font = "11px sans-serif";
      ctx.textBaseline = "top";
      ctx.fillText(bar.label, x + barW / 2, pad.top + plotH + 8);
    });
  }

  function roundRect(ctx, x, y, w, h, r) {
    const radius = Math.min(r, w / 2, h / 2);
    ctx.beginPath();
    ctx.moveTo(x + radius, y);
    ctx.arcTo(x + w, y, x + w, y + h, radius);
    ctx.arcTo(x + w, y + h, x, y + h, radius);
    ctx.arcTo(x, y + h, x, y, radius);
    ctx.arcTo(x, y, x + w, y, radius);
    ctx.closePath();
  }

  /* ========================================================================
     6. Page Renderers: Dashboard (index.html)
     ======================================================================== */

  function renderDashboardPage() {
    const products = state.products;
    const counts = {
      green: products.filter((p) => p.status === "GREEN").length,
      yellow: products.filter((p) => p.status === "YELLOW").length,
      red: products.filter((p) => p.status === "RED").length
    };
    const total = products.length;
    const totalUnits = products.reduce((sum, p) => sum + p.stock, 0);
    const categories = new Set(products.map((p) => p.category)).size;

    const cutoff7 = shiftDateIso(6);
    const weeklySales = state.sales.filter((s) => s.saleDate >= cutoff7);
    const weeklyUnits = weeklySales.reduce((sum, s) => sum + s.quantity, 0);
    const weeklyRevenue = weeklySales.reduce((sum, s) => sum + s.totalAmount, 0);

    setText("kpiTotalProducts", total);
    setText("kpiCategoriesBadge", `${categories} categories`);
    setText("kpiTotalUnits", `${totalUnits.toLocaleString()} total units in shop`);
    setText("kpiHealthyCount", counts.green);
    setText("kpiHealthyPct", `${total ? Math.round((counts.green / total) * 100) : 0}% of catalog optimal`);
    setText("kpiWarningCount", counts.yellow);
    setText("kpiCriticalCount", counts.red);
    setText("kpiWeeklyUnits", weeklyUnits.toLocaleString());
    setText("kpiRevenueBadge", formatCurrency(weeklyRevenue));
    setText("lastUpdatedLabel", `Updated ${new Date().toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" })}`);

    // Populate product dropdown for Demand Chart
    const chartSelect = document.getElementById("chartProductSelect");
    if (chartSelect) {
      const currentVal = chartSelect.value || "all";
      chartSelect.innerHTML =
        `<option value="all">All Products (Combined)</option>` +
        products
          .map((p) => `<option value="${escapeHtml(p.id)}">${escapeHtml(p.name)}</option>`)
          .join("");
      if ([...chartSelect.options].some((o) => o.value === currentVal)) {
        chartSelect.value = currentVal;
      }
    }

    renderDemandChartFromControls();
    drawHealthDonutChart(counts);
    renderAlertsPanel();
    renderDashboardWatchlist();
  }

  async function renderDemandChartFromControls() {
    const productSelect = document.getElementById("chartProductSelect");
    const daysSelect = document.getElementById("chartDaysSelect");
    if (!productSelect || !daysSelect) return;

    const productId = productSelect.value || "all";
    const days = Number(daysSelect.value || 14);

    if (state.mode === "live") {
      try {
        const res = await apiFetchJson(
          `/api/dashboard/charts?productId=${encodeURIComponent(productId)}&days=${days}`
        );
        if (Array.isArray(res?.demandChart)) {
          state.chartSeries = res.demandChart;
        } else if (Array.isArray(res)) {
          state.chartSeries = res;
        } else {
          state.chartSeries = computeChartSeriesFromSales(state.sales, productId, days);
        }
      } catch (_) {
        state.chartSeries = computeChartSeriesFromSales(state.sales, productId, days);
      }
    } else {
      state.chartSeries = computeChartSeriesFromSales(state.sales, productId, days);
    }

    let reorderThreshold = null;
    if (productId !== "all") {
      const selectedProd = state.products.find((p) => String(p.id) === String(productId));
      if (selectedProd) reorderThreshold = selectedProd.reorderPoint;
    }
    drawDemandChart(state.chartSeries, reorderThreshold);
  }

  function renderAlertsPanel() {
    const listEl = document.getElementById("alertsList");
    const badgeEl = document.getElementById("activeAlertsBadge");
    if (!listEl) return;

    const alerts = state.alerts;
    if (badgeEl) badgeEl.textContent = String(alerts.length);

    if (alerts.length === 0) {
      listEl.innerHTML = `
        <div class="alert-item alert-green">
          <div>
            <div class="alert-title">All Stock Levels Optimal</div>
            <div class="alert-desc">No low-stock or overstock alerts at this moment.</div>
          </div>
          <span class="status-pill status-green">Healthy</span>
        </div>`;
      return;
    }

    listEl.innerHTML = alerts
      .map((a) => {
        const cls = a.severity === "RED" ? "alert-red" : a.severity === "YELLOW" ? "alert-yellow" : "alert-green";
        const pillCls = statusClass(a.severity);
        return `
          <div class="alert-item ${cls}">
            <div>
              <div class="alert-title">${escapeHtml(a.productName)}</div>
              <div class="alert-desc">${escapeHtml(a.message)}</div>
              <div class="alert-meta">Current: ${a.currentStock} units &middot; Threshold: ${a.threshold}</div>
            </div>
            <div style="display:flex;flex-direction:column;align-items:flex-end;gap:6px;">
              <span class="status-pill ${pillCls}">${escapeHtml(a.severity)}</span>
              ${
                a.type !== "OVERSTOCK" && a.productId
                  ? `<button type="button" class="btn btn-sm btn-secondary" data-restock-id="${escapeHtml(a.productId)}">Restock</button>`
                  : ""
              }
            </div>
          </div>`;
      })
      .join("");
  }

  function renderDashboardWatchlist() {
    const tbody = document.getElementById("dashboardWatchlistBody");
    if (!tbody) return;

    const rank = { RED: 0, YELLOW: 1, GREEN: 2 };
    const sorted = [...state.products].sort((a, b) => {
      if (rank[a.status] !== rank[b.status]) return rank[a.status] - rank[b.status];
      return b.forecast7d - a.forecast7d;
    });

    if (sorted.length === 0) {
      tbody.innerHTML = `<tr><td colspan="6" class="empty-cell">No products found. Add products to begin tracking.</td></tr>`;
      return;
    }

    tbody.innerHTML = sorted
      .slice(0, 8)
      .map((p) => {
        const label = statusLabel(p.status, p.stock, p.maxStock);
        return `
          <tr>
            <td>
              <div class="product-cell-name">${escapeHtml(p.name)}</div>
              <div class="product-cell-sub">${escapeHtml(p.sku)} &middot; ${escapeHtml(p.category)}</div>
            </td>
            <td><strong>${p.stock}</strong></td>
            <td>${p.reorderPoint}</td>
            <td>${p.forecast7d || computeProduct7DayForecast(state.sales, p.id)} units</td>
            <td><span class="status-pill ${statusClass(p.status)}">${escapeHtml(label)}</span></td>
            <td>
              <button type="button" class="btn btn-sm btn-secondary" data-restock-id="${escapeHtml(p.id)}">
                + Stock
              </button>
            </td>
          </tr>`;
      })
      .join("");
  }

  /* ========================================================================
     7. Page Renderers: Products (products.html)
     ======================================================================== */

  function renderProductsPage() {
    const supplierSelect = document.getElementById("productSupplier");
    if (supplierSelect) {
      const prev = supplierSelect.value;
      supplierSelect.innerHTML =
        `<option value="">-- Select Supplier (Optional) --</option>` +
        state.suppliers
          .map((s) => `<option value="${escapeHtml(s.id)}">${escapeHtml(s.name)}</option>`)
          .join("");
      if (prev) supplierSelect.value = prev;
    }

    const catFilter = document.getElementById("productCategoryFilter");
    if (catFilter) {
      const prevCat = catFilter.value || "all";
      const categories = [...new Set(state.products.map((p) => p.category))].sort();
      catFilter.innerHTML =
        `<option value="all">All Categories</option>` +
        categories.map((c) => `<option value="${escapeHtml(c)}">${escapeHtml(c)}</option>`).join("");
      if ([...catFilter.options].some((o) => o.value === prevCat)) {
        catFilter.value = prevCat;
      }
    }

    renderProductsTable();
  }

  function renderProductsTable() {
    const tbody = document.getElementById("productsTableBody");
    if (!tbody) return;

    const search = (document.getElementById("productSearchInput")?.value || "").trim().toLowerCase();
    const cat = document.getElementById("productCategoryFilter")?.value || "all";
    const status = document.getElementById("productStatusFilter")?.value || "all";

    const filtered = state.products.filter((p) => {
      const matchesSearch =
        !search ||
        p.name.toLowerCase().includes(search) ||
        p.sku.toLowerCase().includes(search) ||
        p.supplierName.toLowerCase().includes(search);
      const matchesCat = cat === "all" || p.category === cat;
      const matchesStatus = status === "all" || p.status === status;
      return matchesSearch && matchesCat && matchesStatus;
    });

    setText("productsCountLabel", `Showing ${filtered.length} of ${state.products.length} products`);

    if (filtered.length === 0) {
      tbody.innerHTML = `<tr><td colspan="7" class="empty-cell">No matching products found.</td></tr>`;
      return;
    }

    tbody.innerHTML = filtered
      .map((p) => {
        const cap = Math.max(p.maxStock, p.stock, 1);
        const pct = Math.min(100, Math.round((p.stock / cap) * 100));
        const fillClass = p.status === "RED" ? "fill-red" : p.status === "YELLOW" ? "fill-yellow" : "fill-green";
        const label = statusLabel(p.status, p.stock, p.maxStock);

        return `
          <tr>
            <td>
              <div class="product-cell-name">${escapeHtml(p.name)}</div>
              <div class="product-cell-sub">${escapeHtml(p.sku)} &middot; ${escapeHtml(p.supplierName)}</div>
            </td>
            <td>${escapeHtml(p.category)}</td>
            <td>${formatCurrency(p.unitPrice)}</td>
            <td>
              <div class="stock-bar-wrap">
                <div class="stock-bar-text">
                  <span>${p.stock} units</span>
                  <span>${pct}%</span>
                </div>
                <div class="stock-bar-track">
                  <div class="stock-bar-fill ${fillClass}" style="width:${pct}%"></div>
                </div>
              </div>
            </td>
            <td>${p.reorderPoint} / ${p.maxStock}</td>
            <td><span class="status-pill ${statusClass(p.status)}">${escapeHtml(label)}</span></td>
            <td>
              <div class="action-group">
                <button type="button" class="btn btn-sm btn-secondary" data-restock-id="${escapeHtml(p.id)}">
                  + Restock
                </button>
                <button type="button" class="btn btn-sm btn-danger-ghost" data-delete-id="${escapeHtml(p.id)}" title="Delete Product">
                  Delete
                </button>
              </div>
            </td>
          </tr>`;
      })
      .join("");
  }

  /* ========================================================================
     8. Page Renderers: Sales (sales.html)
     ======================================================================== */

  function renderSalesPage() {
    const today = todayIso();
    const saleDateInput = document.getElementById("saleDate");
    if (saleDateInput && !saleDateInput.value) {
      saleDateInput.value = today;
    }

    const selectEl = document.getElementById("saleProductSelect");
    if (selectEl) {
      const prev = selectEl.value;
      selectEl.innerHTML =
        `<option value="">-- Choose a product --</option>` +
        state.products
          .map(
            (p) =>
              `<option value="${escapeHtml(p.id)}" ${p.stock <= 0 ? "disabled" : ""}>
                ${escapeHtml(p.name)} (${p.stock} in stock · ${formatCurrency(p.unitPrice)})
              </option>`
          )
          .join("");
      if (prev && [...selectEl.options].some((o) => o.value === prev && !o.disabled)) {
        selectEl.value = prev;
      }
    }

    // Sales KPIs
    const todaySales = state.sales.filter((s) => s.saleDate === today);
    const todayUnits = todaySales.reduce((acc, s) => acc + s.quantity, 0);
    const todayRev = todaySales.reduce((acc, s) => acc + s.totalAmount, 0);

    const cutoff7 = shiftDateIso(6);
    const weekSales = state.sales.filter((s) => s.saleDate >= cutoff7);
    const weekUnits = weekSales.reduce((acc, s) => acc + s.quantity, 0);
    const weekRev = weekSales.reduce((acc, s) => acc + s.totalAmount, 0);

    const productTotals = new Map();
    weekSales.forEach((s) => {
      productTotals.set(s.productName, (productTotals.get(s.productName) || 0) + s.quantity);
    });
    let topName = "No sales yet";
    let topQty = 0;
    productTotals.forEach((qty, name) => {
      if (qty > topQty) {
        topQty = qty;
        topName = name;
      }
    });

    setText("salesTodayUnits", todayUnits.toLocaleString());
    setText("salesTodayOrders", `${todaySales.length} transactions today`);
    setText("salesTodayRevenue", formatCurrency(todayRev));
    setText("salesWeekUnits", weekUnits.toLocaleString());
    setText("salesWeekRevenue", `${formatCurrency(weekRev)} weekly revenue`);
    setText("salesTopProduct", topName);
    setText("salesTopProductQty", `${topQty} units this week`);

    // 7-day sales bar chart
    const bars = [];
    for (let i = 6; i >= 0; i--) {
      const dateStr = shiftDateIso(i);
      const units = state.sales
        .filter((s) => s.saleDate === dateStr)
        .reduce((acc, s) => acc + s.quantity, 0);
      bars.push({ date: dateStr, label: dateStr.slice(5), units });
    }
    drawSalesBarChart(bars);

    updateSalePreview();
    renderSalesTable();
  }

  function updateSalePreview() {
    const productId = document.getElementById("saleProductSelect")?.value;
    const qty = Number(document.getElementById("saleQuantity")?.value || 0);
    const prod = state.products.find((p) => String(p.id) === String(productId));

    const unitPriceEl = document.getElementById("previewUnitPrice");
    const totalEl = document.getElementById("previewTotalAmount");
    const remainEl = document.getElementById("previewRemainingStock");
    if (!unitPriceEl || !totalEl || !remainEl) return;

    if (!prod) {
      unitPriceEl.textContent = "₹0.00";
      totalEl.textContent = "₹0.00";
      remainEl.innerHTML = "--";
      return;
    }

    unitPriceEl.textContent = formatCurrency(prod.unitPrice);
    totalEl.textContent = formatCurrency(prod.unitPrice * Math.max(0, qty));

    const remaining = prod.stock - qty;
    if (remaining < 0) {
      remainEl.innerHTML = `<span class="status-pill status-red">Exceeds stock (${prod.stock} avail.)</span>`;
    } else {
      const nextStatus = computeStockStatus(remaining, prod.reorderPoint, prod.maxStock);
      const nextLabel = statusLabel(nextStatus, remaining, prod.maxStock);
      remainEl.innerHTML = `<strong>${remaining} units</strong> <span class="status-pill ${statusClass(nextStatus)}">${nextLabel}</span>`;
    }
  }

  function renderSalesTable() {
    const tbody = document.getElementById("salesTableBody");
    if (!tbody) return;

    const search = (document.getElementById("salesSearchInput")?.value || "").trim().toLowerCase();
    const sorted = [...state.sales]
      .sort((a, b) => (b.saleDate.localeCompare(a.saleDate) || (Number(b.id) || 0) - (Number(a.id) || 0)))
      .filter(
        (s) =>
          !search ||
          s.productName.toLowerCase().includes(search) ||
          s.note.toLowerCase().includes(search) ||
          s.saleDate.includes(search)
      );

    setText("salesLogCountLabel", `Showing ${Math.min(sorted.length, 30)} of ${sorted.length} records`);

    if (sorted.length === 0) {
      tbody.innerHTML = `<tr><td colspan="6" class="empty-cell">No sales recorded yet.</td></tr>`;
      return;
    }

    tbody.innerHTML = sorted
      .slice(0, 30)
      .map(
        (s) => `
        <tr>
          <td>${escapeHtml(s.saleDate)}</td>
          <td class="product-cell-name">${escapeHtml(s.productName)}</td>
          <td><strong>${s.quantity}</strong></td>
          <td>${formatCurrency(s.unitPrice)}</td>
          <td><strong>${formatCurrency(s.totalAmount)}</strong></td>
          <td class="product-cell-sub">${escapeHtml(s.note || "—")}</td>
        </tr>`
      )
      .join("");
  }

  /* ========================================================================
     9. Shared Modals, Event Wiring & Initialization
     ======================================================================== */

  function setText(id, text) {
    const el = document.getElementById(id);
    if (el) el.textContent = String(text);
  }

  function openRestockModal(productId) {
    const prod = state.products.find((p) => String(p.id) === String(productId));
    const modal = document.getElementById("restockModal");
    if (!prod || !modal) return;

    document.getElementById("restockProductId").value = prod.id;
    document.getElementById("restockProductName").textContent = `${prod.name} (${prod.sku})`;
    document.getElementById("restockCurrentInfo").textContent =
      `Current Stock: ${prod.stock} units · Reorder Point: ${prod.reorderPoint} · Max: ${prod.maxStock}`;
    const qtyInput = document.getElementById("restockQtyInput");
    qtyInput.value = Math.max(10, prod.reorderPoint * 2 - prod.stock);
    modal.hidden = false;
    qtyInput.focus();
  }

  function closeRestockModal() {
    const modal = document.getElementById("restockModal");
    if (modal) modal.hidden = true;
  }

  async function renderCurrentPage() {
    const page = document.body.dataset.page;
    if (page === "dashboard") renderDashboardPage();
    if (page === "products") renderProductsPage();
    if (page === "sales") renderSalesPage();
  }

  function bindEvents() {
    // Mobile sidebar drawer
    const menuToggle = document.getElementById("menuToggle");
    const sidebar = document.getElementById("sidebar");
    if (menuToggle && sidebar) {
      menuToggle.addEventListener("click", () => sidebar.classList.toggle("open"));
    }

    // Download Weekly CSV Report
    document.getElementById("downloadReportBtn")?.addEventListener("click", triggerWeeklyReportDownload);

    // Refresh / Retry Backend
    document.getElementById("refreshDashboardBtn")?.addEventListener("click", async () => {
      await loadAllData();
      await renderCurrentPage();
      showToast("Dashboard refreshed.", "green");
    });

    document.getElementById("retryLiveBtn")?.addEventListener("click", async () => {
      await loadAllData();
      await renderCurrentPage();
      showToast(
        state.mode === "live"
          ? "Connected to live Java backend!"
          : "Java backend still unreachable — staying in Preview Mode.",
        state.mode === "live" ? "green" : "yellow"
      );
    });

    document.getElementById("resetDemoBtn")?.addEventListener("click", async () => {
      localStorage.removeItem(STORAGE_KEY);
      await loadAllData();
      await renderCurrentPage();
      showToast("Sample preview data reset.", "green");
    });

    // Dashboard Chart Controls
    document.getElementById("chartProductSelect")?.addEventListener("change", renderDemandChartFromControls);
    document.getElementById("chartDaysSelect")?.addEventListener("change", renderDemandChartFromControls);

    // Delegate Restock & Delete clicks across tables/alerts
    document.addEventListener("click", async (evt) => {
      const restockBtn = evt.target.closest("[data-restock-id]");
      if (restockBtn) {
        openRestockModal(restockBtn.dataset.restockId);
        return;
      }

      const deleteBtn = evt.target.closest("[data-delete-id]");
      if (deleteBtn) {
        const id = deleteBtn.dataset.deleteId;
        const prod = state.products.find((p) => String(p.id) === String(id));
        if (!prod || !confirm(`Remove "${prod.name}" from inventory?`)) return;
        try {
          await deleteProduct(id);
          await loadAllData();
          await renderCurrentPage();
          showToast(`Removed "${prod.name}".`, "yellow");
        } catch (err) {
          showToast(err.message || "Failed to delete product.", "red");
        }
      }
    });

    // Restock Modal Controls
    document.getElementById("closeRestockModal")?.addEventListener("click", closeRestockModal);
    document.getElementById("cancelRestockBtn")?.addEventListener("click", closeRestockModal);
    document.getElementById("restockModal")?.addEventListener("click", (evt) => {
      if (evt.target.id === "restockModal") closeRestockModal();
    });

    document.getElementById("restockForm")?.addEventListener("submit", async (evt) => {
      evt.preventDefault();
      const id = document.getElementById("restockProductId").value;
      const qty = Number(document.getElementById("restockQtyInput").value);
      if (!qty || qty <= 0) return;

      try {
        await restockProduct(id, qty);
        closeRestockModal();
        await loadAllData();
        await renderCurrentPage();
        showToast(`Added ${qty} units to inventory.`, "green");
      } catch (err) {
        showToast(err.message || "Could not restock product.", "red");
      }
    });

    // Add Product Form (products.html)
    document.getElementById("addProductForm")?.addEventListener("submit", async (evt) => {
      evt.preventDefault();
      const payload = {
        name: document.getElementById("productName").value.trim(),
        sku: document.getElementById("productSku").value.trim(),
        category: document.getElementById("productCategory").value.trim(),
        unitPrice: Number(document.getElementById("productPrice").value),
        stock: Number(document.getElementById("productStock").value),
        reorderPoint: Number(document.getElementById("productReorder").value),
        maxStock: Number(document.getElementById("productMaxStock").value),
        leadTimeDays: Number(document.getElementById("productLeadTime")?.value || 3),
        supplierId: document.getElementById("productSupplier").value || 1
      };

      if (payload.maxStock < payload.reorderPoint) {
        showToast("Max Capacity should be greater than or equal to Reorder Point.", "yellow");
        return;
      }

      try {
        await createProduct(payload);
        evt.target.reset();
        await loadAllData();
        await renderCurrentPage();
        showToast(`Added "${payload.name}" to catalog.`, "green");
      } catch (err) {
        showToast(err.message || "Failed to add product.", "red");
      }
    });

    // Product Search / Filters
    document.getElementById("productSearchInput")?.addEventListener("input", renderProductsTable);
    document.getElementById("productCategoryFilter")?.addEventListener("change", renderProductsTable);
    document.getElementById("productStatusFilter")?.addEventListener("change", renderProductsTable);

    // Record Sale Form (sales.html)
    document.getElementById("saleProductSelect")?.addEventListener("change", updateSalePreview);
    document.getElementById("saleQuantity")?.addEventListener("input", updateSalePreview);
    document.getElementById("resetSaleFormBtn")?.addEventListener("click", () => {
      setTimeout(() => {
        const d = document.getElementById("saleDate");
        if (d) d.value = todayIso();
        updateSalePreview();
      }, 0);
    });

    document.getElementById("recordSaleForm")?.addEventListener("submit", async (evt) => {
      evt.preventDefault();
      const productId = document.getElementById("saleProductSelect").value;
      const quantity = Number(document.getElementById("saleQuantity").value);
      const saleDate = document.getElementById("saleDate").value || todayIso();
      const note = document.getElementById("saleNote").value.trim();

      if (!productId) {
        showToast("Please select a product first.", "yellow");
        return;
      }

      try {
        await recordSale({ productId, quantity, saleDate, note });
        document.getElementById("saleNote").value = "";
        document.getElementById("saleQuantity").value = "1";
        await loadAllData();
        await renderCurrentPage();

        const updated = state.products.find((p) => String(p.id) === String(productId));
        if (updated && updated.status === "RED") {
          showToast(`Sale recorded! Alert: ${updated.name} is now CRITICAL (${updated.stock} left).`, "red");
        } else if (updated && updated.status === "YELLOW") {
          showToast(`Sale recorded! Warning: ${updated.name} is nearing reorder point.`, "yellow");
        } else {
          showToast("Sale recorded and inventory updated.", "green");
        }
      } catch (err) {
        showToast(err.message || "Failed to record sale.", "red");
      }
    });

    document.getElementById("salesSearchInput")?.addEventListener("input", renderSalesTable);

    // Responsive redraw of Canvas charts on window resize
    let resizeTimer = null;
    window.addEventListener("resize", () => {
      clearTimeout(resizeTimer);
      resizeTimer = setTimeout(() => {
        if (document.body.dataset.page === "dashboard") {
          renderDemandChartFromControls();
          const counts = {
            green: state.products.filter((p) => p.status === "GREEN").length,
            yellow: state.products.filter((p) => p.status === "YELLOW").length,
            red: state.products.filter((p) => p.status === "RED").length
          };
          drawHealthDonutChart(counts);
        } else if (document.body.dataset.page === "sales") {
          renderSalesPage();
        }
      }, 150);
    });
  }

  async function init() {
    bindEvents();
    await loadAllData();
    await renderCurrentPage();
  }

  document.addEventListener("DOMContentLoaded", init);
})();
