package com.epu.bank.models;

import java.io.Serializable;
import java.text.DecimalFormat;

/**
 * Model biểu diễn thông tin trạng thái của một trạm ATM trong mạng lưới
 */
public class ATMStation implements Serializable {
    private static final long serialVersionUID = 1L;

    private String stationId;          // ATM01, ATM02, ATM03
    private String name;               // ATM ĐH Điện Lực (EPU)
    private String location;           // 235 Hoàng Quốc Việt, Cầu Giấy, Hà Nội
    private String status;             // ONLINE, OFFLINE, MAINTENANCE
    private String ipAddress;          // 127.0.0.1 hoặc --
    private long lastHeartbeat;        // Timestamp ms của lần ping cuối
    private double cashVault;          // Quỹ tiền mặt hiện có trong máy
    private int transactionCount;      // Tổng số lệnh giao dịch thực hiện

    public ATMStation(String stationId, String name, String location, double initialCash) {
        this.stationId = stationId;
        this.name = name;
        this.location = location;
        this.status = "OFFLINE";
        this.ipAddress = "--";
        this.lastHeartbeat = 0L;
        this.cashVault = initialCash;
        this.transactionCount = 0;
    }

    public String getStationId() { return stationId; }
    public void setStationId(String stationId) { this.stationId = stationId; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getLocation() { return location; }
    public void setLocation(String location) { this.location = location; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public String getIpAddress() { return ipAddress; }
    public void setIpAddress(String ipAddress) { this.ipAddress = ipAddress; }

    public long getLastHeartbeat() { return lastHeartbeat; }
    public void setLastHeartbeat(long lastHeartbeat) { this.lastHeartbeat = lastHeartbeat; }

    public double getCashVault() { return cashVault; }
    public void setCashVault(double cashVault) { this.cashVault = cashVault; }

    public int getTransactionCount() { return transactionCount; }
    public void setTransactionCount(int transactionCount) { this.transactionCount = transactionCount; }

    public String getFormattedCashVault() {
        DecimalFormat df = new DecimalFormat("#,### đ");
        return df.format(cashVault);
    }

    public boolean isOnline(long maxAgeMs) {
        if ("MAINTENANCE".equalsIgnoreCase(status)) return false;
        if (!"ONLINE".equalsIgnoreCase(status)) return false;
        return (System.currentTimeMillis() - lastHeartbeat) <= maxAgeMs;
    }
}
