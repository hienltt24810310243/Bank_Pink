package com.epu.bank.app;

import com.epu.bank.models.ATMStation;
import com.epu.bank.services.ATMNetworkManager;
import com.epu.bank.ui.ATMMainFrame;

import javax.swing.*;
import java.awt.*;
import java.util.Map;

/**
 * Điểm khởi chạy chính ứng dụng Giao diện Đồ họa Java Swing ATM
 * Đề tài 11 - Hệ thống ATM mô phỏng (Khoa CNTT - Đại học Điện Lực)
 * 
 * Hỗ trợ mở đồng thời nhiều cây ATM độc lập từ cùng 1 file MainApp:
 * - Chạy lần 1: Tự động khởi tạo ATM01 (Cầu Giấy)
 * - Chạy lần 2: Tự động phát hiện ATM01 đang chạy, khởi tạo tiếp ATM02 (Đống Đa)
 * - Chạy lần 3: Tự động phát hiện ATM01 & ATM02 đang chạy, khởi tạo tiếp ATM03 (Hà Đông)
 */
public class MainApp {
    public static void main(String[] args) {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            // Thêm dòng này để TẤT CẢ nút bấm trên toàn hệ thống không bị Windows đè trắng
            UIManager.put("ButtonUI", "javax.swing.plaf.basic.BasicButtonUI");
        } catch (Exception ignored) {}

        SwingUtilities.invokeLater(() -> {
            // Tự động kiểm tra mạng lưới để chọn trạm ATM còn trống chưa Online
            int atmIndex = 0;
            try {
                Map<String, ATMStation> stations = ATMNetworkManager.getAllStations();
                boolean atm1Online = stations.get("ATM01") != null && stations.get("ATM01").isOnline(ATMNetworkManager.TIMEOUT_MS);
                boolean atm2Online = stations.get("ATM02") != null && stations.get("ATM02").isOnline(ATMNetworkManager.TIMEOUT_MS);
                boolean atm3Online = stations.get("ATM03") != null && stations.get("ATM03").isOnline(ATMNetworkManager.TIMEOUT_MS);

                if (atm1Online && !atm2Online) {
                    atmIndex = 1; // Mở ATM02
                } else if (atm1Online && atm2Online && !atm3Online) {
                    atmIndex = 2; // Mở ATM03
                } else if (atm1Online && atm2Online && atm3Online) {
                    atmIndex = 0; // Đã đủ 3 trạm -> mở thêm instance bổ sung
                }
            } catch (Exception ignored) {
            }

            // Tự động tính toán vị trí so le để các cửa sổ không bị đè che khuất nhau
            Dimension screenSize = Toolkit.getDefaultToolkit().getScreenSize();
            int posX = Math.max(20, 30 + (atmIndex * 70));
            int posY = Math.max(20, 25 + (atmIndex * 45));

            ATMMainFrame frame = new ATMMainFrame(atmIndex, posX, posY);
            frame.setVisible(true);

            System.out.println(">>> ĐÃ KHỞI CHẠY THÀNH CÔNG CÂY ATM0" + (atmIndex + 1) + " TỪ MAINAPP!");
        });
    }
}
