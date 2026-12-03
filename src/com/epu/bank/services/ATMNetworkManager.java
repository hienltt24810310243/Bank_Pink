package com.epu.bank.services;

import com.epu.bank.models.ATMStation;

import java.io.*;
import java.text.DecimalFormat;
import java.text.SimpleDateFormat;
import java.util.*;

/**
 * Quản lý trạng thái kết nối mạng lưới ATM phân tán (Hỗ trợ đa tiến trình qua File Serialization)
 */
public class ATMNetworkManager {
    private static final String NETWORK_FILE = "atm_network.dat";
    public static final long TIMEOUT_MS = 4500L; // Sau 4.5 giây không gửi Heartbeat sẽ coi là Mất kết nối

    public static class NetworkDataWrapper implements Serializable {
        private static final long serialVersionUID = 1L;
        public Map<String, ATMStation> stations = new LinkedHashMap<>();
        public List<String> logs = new ArrayList<>();
    }

    private static NetworkDataWrapper loadData() {
        File file = new File(NETWORK_FILE);
        if (!file.exists()) {
            NetworkDataWrapper defaultData = createDefaultNetworkData();
            saveData(defaultData);
            return defaultData;
        }

        try (ObjectInputStream ois = new ObjectInputStream(new FileInputStream(file))) {
            return (NetworkDataWrapper) ois.readObject();
        } catch (Exception e) {
            NetworkDataWrapper defaultData = createDefaultNetworkData();
            saveData(defaultData);
            return defaultData;
        }
    }

    private static void saveData(NetworkDataWrapper data) {
        try (ObjectOutputStream oos = new ObjectOutputStream(new FileOutputStream(NETWORK_FILE))) {
            oos.writeObject(data);
        } catch (IOException e) {
            System.err.println("[NETWORK GHI LỖI]: " + e.getMessage());
        }
    }

    private static NetworkDataWrapper createDefaultNetworkData() {
        NetworkDataWrapper wrapper = new NetworkDataWrapper();
        wrapper.stations.put("ATM01", new ATMStation("ATM01", "ATM ĐH Điện Lực (EPU)", "235 Hoàng Quốc Việt, Cầu Giấy, Hà Nội", 208400000.0));
        wrapper.stations.put("ATM02", new ATMStation("ATM02", "ATM Chi nhánh Đống Đa", "100 Tây Sơn, Đống Đa, Hà Nội", 75000000.0));
        wrapper.stations.put("ATM03", new ATMStation("ATM03", "ATM Chi nhánh Hà Đông", "10 Trần Phú, Hà Đông, Hà Nội", 48000000.0));
        
        SimpleDateFormat sdf = new SimpleDateFormat("HH:mm:ss");
        String now = sdf.format(new Date());
        wrapper.logs.add("[" + now + "] [HỆ THỐNG] Máy chủ EPU Core Banking Server đã khởi động thành công trên cổng TCP 8888.");
        wrapper.logs.add("[" + now + "] [KẾT NỐI] Đã nạp thành công danh mục 3 trạm ATM phân tán.");
        return wrapper;
    }

    private static void appendLog(NetworkDataWrapper wrapper, String msg) {
        SimpleDateFormat sdf = new SimpleDateFormat("HH:mm:ss");
        String line = "[" + sdf.format(new Date()) + "] " + msg;
        wrapper.logs.add(line);
        // Giữ tối đa 200 dòng log
        if (wrapper.logs.size() > 200) {
            wrapper.logs.remove(0);
        }
    }

    /**
     * ATM gửi nhịp tim (Heartbeat) định kỳ lên Server
     */
    public static synchronized void sendHeartbeat(String stationId, String ip) {
        NetworkDataWrapper data = loadData();
        ATMStation st = data.stations.get(stationId);
        if (st == null) return;

        boolean wasOffline = !st.isOnline(TIMEOUT_MS) && !"MAINTENANCE".equalsIgnoreCase(st.getStatus());
        st.setLastHeartbeat(System.currentTimeMillis());
        st.setIpAddress(ip);

        if (!"MAINTENANCE".equalsIgnoreCase(st.getStatus())) {
            st.setStatus("ONLINE");
            if (wasOffline) {
                appendLog(data, "[KẾT NỐI] Trạm [" + stationId + " - " + st.getName() + "] đã kết nối trực tuyến (IP: " + ip + ").");
            }
        }
        saveData(data);
    }

    /**
     * Báo một trạm ATM ngắt kết nối (Tắt cửa sổ ATM)
     */
    public static synchronized void setStationOffline(String stationId) {
        NetworkDataWrapper data = loadData();
        ATMStation st = data.stations.get(stationId);
        if (st == null) return;

        if (st.isOnline(TIMEOUT_MS) || "ONLINE".equalsIgnoreCase(st.getStatus())) {
            appendLog(data, "[MẤT KẾT NỐI] Trạm [" + stationId + "] đã ngắt kết nối khỏi hệ thống giám sát.");
        }
        st.setStatus("OFFLINE");
        st.setIpAddress("--");
        st.setLastHeartbeat(0);
        saveData(data);
    }

    /**
     * Chuyển trạm sang chế độ bảo trì
     */
    public static synchronized void setStationMaintenance(String stationId) {
        NetworkDataWrapper data = loadData();
        ATMStation st = data.stations.get(stationId);
        if (st == null) return;

        st.setStatus("MAINTENANCE");
        appendLog(data, "[BẢO TRÌ] Đã chuyển trạm [" + stationId + "] sang chế độ BẢO TRÌ.");
        saveData(data);
    }

    /**
     * Kích hoạt hoạt động trở lại cho trạm ATM
     */
    public static synchronized void setStationOnline(String stationId) {
        NetworkDataWrapper data = loadData();
        ATMStation st = data.stations.get(stationId);
        if (st == null) return;

        st.setStatus("ONLINE");
        st.setIpAddress("127.0.0.1");
        st.setLastHeartbeat(System.currentTimeMillis());
        appendLog(data, "[KÍCH HOẠT] Trạm [" + stationId + "] đã hoạt động trở lại bình thường.");
        saveData(data);
    }

    /**
     * Nạp tiếp quỹ tiền mặt cho cây ATM
     */
    public static synchronized void addCash(String stationId, double amount) {
        NetworkDataWrapper data = loadData();
        ATMStation st = data.stations.get(stationId);
        if (st == null) return;

        st.setCashVault(st.getCashVault() + amount);
        DecimalFormat df = new DecimalFormat("#,###");
        appendLog(data, "[TIẾP QUỸ] Đã tiếp quỹ thành công +" + df.format(amount) + " VNĐ cho trạm " + stationId + ".");
        saveData(data);
    }

    /**
     * Kiểm tra trạm ATM có đang trong trạng thái Bảo trì hay không
     */
    public static synchronized boolean isStationMaintenance(String stationId) {
        if (stationId == null) return false;
        NetworkDataWrapper data = loadData();
        ATMStation st = data.stations.get(stationId);
        return st != null && "MAINTENANCE".equalsIgnoreCase(st.getStatus());
    }

    /**
     * Kiểm tra trạm ATM hiện có đang trực tuyến hay không (dùng để giải phóng phiên nếu trạm giữ phiên bị mất kết nối)
     */
    public static synchronized boolean isStationOnline(String stationId) {
        if (stationId == null) return false;
        NetworkDataWrapper data = loadData();
        ATMStation st = data.stations.get(stationId);
        return st != null && st.isOnline(TIMEOUT_MS);
    }

    /**
     * Đảm bảo trạm ATM không ở chế độ Bảo trì trước khi cho phép giao dịch
     */
    public static synchronized void ensureStationOperational(String stationId) {
        if (isStationMaintenance(stationId)) {
            throw new IllegalStateException("Trạm [" + stationId
                    + "] hiện đang ở chế độ BẢO TRÌ! Vui lòng quay lại sau hoặc chọn trạm ATM khác.");
        }
    }

    /**
     * Đảm bảo trạm ATM sẵn sàng hoạt động và còn đủ tiền mặt trong khay trước khi rút tiền
     */
    public static synchronized void ensureSufficientCashVault(String stationId, double amount) {
        NetworkDataWrapper data = loadData();
        ATMStation st = data.stations.get(stationId);
        if (st == null) return;
        if ("MAINTENANCE".equalsIgnoreCase(st.getStatus())) {
            throw new IllegalStateException("Trạm [" + stationId
                    + "] hiện đang ở chế độ BẢO TRÌ! Vui lòng quay lại sau hoặc chọn trạm ATM khác.");
        }
        if (st.getCashVault() < amount) {
            DecimalFormat df = new DecimalFormat("#,### VNĐ");
            throw new IllegalStateException("Quỹ tiền mặt tại trạm [" + stationId + "] không đủ để chi trả (còn "
                    + df.format(st.getCashVault()) + "). Vui lòng chọn mệnh giá nhỏ hơn hoặc đổi trạm ATM khác!");
        }
    }

    /**
     * Ghi nhận giao dịch thực hiện tại cây ATM
     */
    public static synchronized void recordTransaction(String stationId, double cashDelta, String desc) {
        NetworkDataWrapper data = loadData();
        ATMStation st = data.stations.get(stationId);
        if (st != null) {
            st.setTransactionCount(st.getTransactionCount() + 1);
            st.setCashVault(Math.max(0.0, st.getCashVault() + cashDelta));
            appendLog(data, "[GIAO DỊCH] Trạm [" + stationId + "]: " + desc + " thành công.");
            saveData(data);
        }
    }

    /**
     * Lấy toàn bộ danh sách trạm ATM và đồng thời tự động cập nhật trạm quá hạn timeout thành OFFLINE
     */
    public static synchronized Map<String, ATMStation> getAllStations() {
        NetworkDataWrapper data = loadData();
        long now = System.currentTimeMillis();
        boolean changed = false;

        for (ATMStation st : data.stations.values()) {
            if ("ONLINE".equalsIgnoreCase(st.getStatus())) {
                if (now - st.getLastHeartbeat() > TIMEOUT_MS) {
                    st.setStatus("OFFLINE");
                    st.setIpAddress("--");
                    appendLog(data, "[MẤT KẾT NỐI] Trạm [" + st.getStationId() + "] không có phản hồi tín hiệu nhịp tim (Heartbeat timeout).");
                    changed = true;
                }
            }
        }
        if (changed) {
            saveData(data);
        }
        return data.stations;
    }

    /**
     * Lấy danh sách toàn bộ log sự kiện
     */
    public static synchronized List<String> getAllLogs() {
        NetworkDataWrapper data = loadData();
        return new ArrayList<>(data.logs);
    }

    /**
     * Thêm log tùy chỉnh từ hệ thống
     */
    public static synchronized void logCustomEvent(String msg) {
        NetworkDataWrapper data = loadData();
        appendLog(data, msg);
        saveData(data);
    }
}
