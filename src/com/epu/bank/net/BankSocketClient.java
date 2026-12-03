package com.epu.bank.net;

import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;

/**
 * TCP Socket Client chạy tại các trạm ATM Kiosk, tự động ký HMAC-SHA256 và gửi lệnh về NOC Server cổng 8888.
 */
public class BankSocketClient {
    private final String host;
    private final int port;
    private volatile boolean connected = false;

    public BankSocketClient(String host, int port) {
        this.host = host;
        this.port = port;
    }

    public boolean isConnected() {
        return connected;
    }

    public BankSocketProtocol.SocketResponse send(BankSocketProtocol.SocketRequest req) throws IOException {
        SocketSecurityUtil.signRequest(req);
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), 1500);
            int readTimeoutMs = BankSocketProtocol.CMD_REQUEST_OTP.equals(req.getCommand()) ? 16000 : 4500;
            socket.setSoTimeout(readTimeoutMs);

            ObjectOutputStream oos = new ObjectOutputStream(socket.getOutputStream());
            oos.flush();
            ObjectInputStream ois = new ObjectInputStream(socket.getInputStream());

            oos.writeObject(req);
            oos.flush();

            Object obj = ois.readObject();
            if (!(obj instanceof BankSocketProtocol.SocketResponse)) {
                throw new IOException("Phản hồi từ Server không đúng định dạng SocketResponse!");
            }
            connected = true;
            return (BankSocketProtocol.SocketResponse) obj;
        } catch (ClassNotFoundException e) {
            throw new IOException("Không giải mã được phản hồi từ Server: " + e.getMessage(), e);
        } catch (IOException ex) {
            connected = false;
            throw ex;
        }
    }
}
