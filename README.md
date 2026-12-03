# HỆ THỐNG MÔ PHỎNG MÁY GIAO DỊCH TỰ ĐỘNG ATM (EPU BANKING)
**Học phần:** Lập trình Java - Khoa Công nghệ Thông tin - Trường Đại học Điện Lực (EPU)  
**Đề tài 11:** Hệ thống ATM mô phỏng  
**Giảng viên hướng dẫn:** TS. HOÀNG XUÂN HIỂN  
**Nhóm sinh viên thực hiện:**
1. **Lê Thị Thúy Hiền** - MSV: `24810310243` (Trưởng nhóm)
2. **Nguyễn Minh Đức** - MSV: `24810310242`
3. **Vũ Bình An** - MSV: `24810310241`  
**Lớp:** D19CNPM3 | **Khóa:** 2024 - 2029

---

## 1. Cấu trúc thư mục dự án
```text
D:\Java\EPU_Bank_ATM_Java
│
├── src\com\epu\bank
│   ├── models\
│   │   ├── Account.java                (Thực thể Tài khoản, implements Serializable)
│   │   └── Transaction.java            (Thực thể Giao dịch, implements Serializable)
│   │
│   ├── exceptions\
│   │   ├── InvalidCredentialsException.java   (Ngoại lệ sai thông tin đăng nhập)
│   │   ├── AccountLockedException.java        (Ngoại lệ tài khoản bị khóa sai 3 lần)
│   │   ├── InsufficientFundsException.java    (Ngoại lệ không đủ số dư)
│   │   └── InvalidAmountException.java        (Ngoại lệ số tiền không hợp lệ / không phải bội số 50k)
│   │
│   ├── storage\
│   │   └── FileStorageManager.java     (Serialization ghi/đọc Map<String, Account> ra file nhị phân)
│   │
│   ├── services\
│   │   └── ATMService.java             (Xử lý nghiệp vụ lõi: Đăng nhập, rút tiền, nạp tiền, chuyển khoản, đổi PIN, SHA-256)
│   │
│   ├── ui\
│   │   ├── ATMMainFrame.java           (Giao diện Kiosk ATM chuẩn 100% .NET Form1 & các màn hình UcScreen)
│   │   ├── ReceiptDialog.java          (Hộp thoại Hóa đơn Biên lai In nhiệt ATM & Xuất Notepad FormReceipt)
│   │   └── NOCServerDashboardFrame.java(Màn hình Trung tâm Giám sát Mạng lưới ATM NOC FormServerDashboard)
│   │
│   └── app\
│       ├── MainApp.java                (Điểm khởi chạy Giao diện đồ họa ATM Kiosk GUI)
│       └── ATMConsoleApp.java          (Điểm khởi chạy Giao diện dòng lệnh Console CLI)
│
├── bin\                                (Thư mục chứa các tệp .class đã biên dịch thành công)
├── atm_data.dat                        (Tệp nhị phân lưu trữ toàn bộ dữ liệu tài khoản và lịch sử giao dịch)
├── Run_ATM_GUI.bat                     (Khởi chạy ngay Giao diện Đồ họa ATM Kiosk Client)
├── Run_NOC_Dashboard.bat               (Khởi chạy ngay Trung tâm Giám sát Mạng lưới ATM NOC)
├── Run_ATM_Console.bat                 (Khởi chạy ngay Giao diện Dòng lệnh Console)
├── Build_and_Compile.bat               (Biên dịch lại toàn bộ dự án Java)
└── README.md
```

---

## 2. Hướng dẫn chạy chương trình

### Cách 1: Chạy nhanh bằng 1 click chuột (File Batch)
Trong thư mục `D:\Java\EPU_Bank_ATM_Java`, bạn chỉ cần nhấp đúp:
* **`Run_ATM_GUI.bat`**: Khởi chạy ngay **Giao diện Đồ họa ATM Kiosk** (Chuẩn 100% Form1 C# .NET: Thanh header macOS dots, màn hình đăng nhập bên trái, bàn phím số phần cứng bên phải, chuyển màn hình bung rộng).
* **`Run_NOC_Dashboard.bat`**: Khởi chạy ngay **Trung tâm Giám sát Mạng lưới ATM (NOC)** (Chuẩn 100% FormServerDashboard .NET: 4 thẻ thống kê, danh sách trạm, nhật ký live log).
* **`Run_ATM_Console.bat`**: Khởi chạy ngay **Giao diện Dòng lệnh Console** (Chuẩn 100% rubric Đề tài 11).
* **`Build_and_Compile.bat`**: Tự động biên dịch toàn bộ mã nguồn Java vào thư mục `bin`.

### Cách 2: Chạy trong IntelliJ IDEA
1. Mở **IntelliJ IDEA** -> **File** -> **Open...** -> Trỏ tới: `D:\Java\EPU_Bank_ATM_Java`.
2. Mở thư mục: `src` -> `com` -> `epu` -> `bank` -> `app`.
3. Nhấp chuột phải vào:
   - **`MainApp.java`** -> Chọn **Run 'MainApp.main()'** để chạy Giao diện Kiosk ATM.
   - **`NOCServerDashboardFrame.java`** -> Chọn **Run 'NOCServerDashboardFrame.main()'** để chạy NOC Dashboard.
   - **`ATMConsoleApp.java`** -> Chọn **Run 'ATMConsoleApp.main()'** để chạy Console mode.

---

## 3. Tài khoản kiểm thử có sẵn
* **1001** (Thẻ `9704000000001001`): PIN `123456` | Chủ thẻ: *Nguyễn Văn An* | Số dư: *8,500,000 VNĐ*
* **1002** (Thẻ `9704000000001002`): PIN `111111` | Chủ thẻ: *Trần Thị Bích* | Số dư: *15,200,000 VNĐ*
* **1003** (Thẻ `9704000000001003`): PIN `222222` | Chủ thẻ: *Lê Hoàng Long* | Số dư: *2,000,000 VNĐ*

*Mẹo thao tác trên Kiosk:*
- Nhấp chuột vào ô **`=== KHE CẮM THẺ ATM ===`** để tự động đút thẻ mẫu vào máy.
- Bàn phím số bên phải cho phép gõ mã PIN trực tiếp trên màn hình, nút **CLEAR** xóa số, **ENTER** đăng nhập.
- Khi rút tiền thành công, ô **`▼ KHAY NHẢ TIỀN MẶT ▼`** sẽ nháy thông báo trả tiền mặt kèm âm thanh.
- Nhấn nút **`[ 📡 MỞ TRUNG TÂM GIÁM SÁT NOC ]`** trên thanh tiêu đề để mở bảng điều khiển giám sát đa trạm bất kỳ lúc nào.
