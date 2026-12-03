
package com.networkproxy.ssh;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class SshConnectionManagerIntegrationTest {

    @Test
    void shouldConnectAuthenticateAndCloseSshSession()
            throws Exception {

        // 1. Lấy mật khẩu từ biến môi trường
        String password = System.getenv("SSH_TEST_PASSWORD");

        assertNotNull(password,
                "Chua khai bao SSH_TEST_PASSWORD");

        // 2. Xác định file known_hosts
        // Path knownHosts = Path.of(
        //         System.getProperty("user.home"),
        //         ".ssh",
        //         "known_hosts"
        // );
        Path knownHosts = Path.of(
                System.getProperty("user.home"),
                ".ssh",
                "known_hosts_networkproxy"
        );

        System.out.println("JAVA USER HOME: "
                + System.getProperty("user.home"));

        System.out.println("KNOWN HOSTS PATH: "
                + knownHosts.toAbsolutePath());

        System.out.println("KNOWN HOSTS EXISTS: "
                + java.nio.file.Files.exists(knownHosts));

        System.out.println("KNOWN HOSTS READABLE: "
                + java.nio.file.Files.isReadable(knownHosts));

        // 3. Cấu hình SSH Client
        SshClientConfig config = new SshClientConfig(
                "localhost",
                22,
                "admin",
                10000,
                knownHosts,
                null,
                password
        );

        // 4. Chỉ cho phép kết nối đến localhost
        Set<String> allowedHosts = Set.of("localhost");

        // 5. Khởi tạo Connection Manager
        try (SshConnectionManager manager =
                     new SshConnectionManager(config, allowedHosts)) {

            // 6. Thực hiện kết nối SSH
            try (SshConnection connection = manager.connect(config)) {

                // 7. Kiểm tra session đã kết nối và xác thực
                assertTrue(connection.isConnected(),
                        "SSH session chua duoc xac thuc");

                System.out.println(
                        "SSH CONNECTED - Session ID: "
                                + connection.getSessionId()
                );

                System.out.println(
                        "SSH AUTHENTICATION SUCCESS"
                );

                // Khi thoát try, connection.close() sẽ được gọi.
            }
        }

        System.out.println("SSH SESSION CLOSED");
    }
}
