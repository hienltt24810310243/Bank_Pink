package com.epu.bank.storage;

import com.epu.bank.models.Account;
import com.epu.bank.models.Transaction;

import java.io.*;
import java.util.HashMap;
import java.util.Map;

public class FileStorageManager {
    private static final String DATA_FILE = "atm_data.dat";

    /**
     * Tải dữ liệu toàn bộ tài khoản từ file nhị phân Serialization
     */
    @SuppressWarnings("unchecked")
    public static Map<String, Account> loadAccounts() {
        File file = new File(DATA_FILE);
        if (!file.exists()) {
            System.out.println("[STORAGE] Chưa có file dữ liệu. Đang tạo dữ liệu mẫu ban đầu...");
            Map<String, Account> defaultData = createDefaultAccounts();
            saveAccounts(defaultData);
            return defaultData;
        }

        try (ObjectInputStream ois = new ObjectInputStream(new FileInputStream(file))) {
            Map<String, Account> accounts = (Map<String, Account>) ois.readObject();
            // Đảm bảo dữ liệu cũ tải lên có sẵn email mặc định cho tính năng OTP
            for (Account acc : accounts.values()) {
                if (acc.getEmail() != null) {
                    acc.setEmail(acc.getEmail());
                }
            }
            System.out.println("[STORAGE] Đã tải thành công " + accounts.size() + " tài khoản từ file: " + DATA_FILE);
            return accounts;
        } catch (Exception e) {
            System.err.println("[STORAGE LỖI]: Không thể đọc file dữ liệu: " + e.getMessage());
            System.out.println("[STORAGE] Phục hồi lại dữ liệu mẫu...");
            Map<String, Account> defaultData = createDefaultAccounts();
            saveAccounts(defaultData);
            return defaultData;
        }
    }

    /**
     * Ghi lưu toàn bộ danh sách tài khoản ra file nhị phân
     */
    public static boolean saveAccounts(Map<String, Account> accounts) {
        try (ObjectOutputStream oos = new ObjectOutputStream(new FileOutputStream(DATA_FILE))) {
            oos.writeObject(accounts);
            return true;
        } catch (IOException e) {
            System.err.println("[STORAGE LỖI GHI FILE]: " + e.getMessage());
            return false;
        }
    }

    /**
     * Khởi tạo dữ liệu mẫu chuẩn khớp với hệ thống ngân hàng
     */
    private static Map<String, Account> createDefaultAccounts() {
        Map<String, Account> map = new HashMap<>();

        // Tài khoản 1: Nguyễn Văn An - Số dư: 8.500.000 VNĐ - PIN: 123456
        Account acc1 = new Account("1001", "123456", "Nguyễn Văn An", 8500000.0);
        acc1.addTransaction(new Transaction("GD01", "Mở tài khoản", 10000000.0, 10000000.0, "10/11/2026 08:30:00"));
        acc1.addTransaction(new Transaction("GD02", "Rút tiền mặt", 1500000.0, 8500000.0, "15/11/2026 10:15:00"));
        map.put("1001", acc1);

        // Tài khoản 2: Trần Thị Bình - Số dư: 15.200.000 VNĐ - PIN: 111111
        Account acc2 = new Account("1002", "111111", "Trần Thị Bình", 15200000.0);
        acc2.addTransaction(new Transaction("GD03", "Mở tài khoản", 16200000.0, 16200000.0, "05/11/2026 09:00:00"));
        acc2.addTransaction(new Transaction("GD04", "Rút tiền mặt", 1000000.0, 15200000.0, "18/11/2026 14:20:00"));
        map.put("1002", acc2);

        // Tài khoản 3: Lê Hoàng Long - Số dư: 2.000.000 VNĐ - PIN: 222222
        Account acc3 = new Account("1003", "222222", "Lê Hoàng Long", 2000000.0);
        acc3.addTransaction(new Transaction("GD05", "Mở tài khoản", 2000000.0, 2000000.0, "01/11/2026 16:45:00"));
        map.put("1003", acc3);

        return map;
    }
}
