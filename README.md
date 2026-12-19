# NetworkProxySystem

## Giới thiệu (Project Overview)

NetworkProxySystem là một hệ thống proxy mạng được phát triển bằng Java, cho phép kiểm soát và ghi log các kết nối HTTP và HTTPS. Dự án bao gồm 3 thành phần chính hoạt động độc lập nhưng kết nối chặt chẽ với nhau:

1. **Proxy Server** (port 8080): Máy chủ proxy xử lý các kết nối từ client
2. **Admin API** (port 8081): Backend Spring Boot cung cấp REST API
3. **Admin Web**: Giao diện quản trị web (HTML/CSS/JavaScript thuần)

### Sơ đồ kiến trúc

```
┌─────────┐         ┌──────────────────┐         ┌──────────┐
│ Client  │────────▶│ Proxy Server     │────────▶│ Internet │
└─────────┘         │ (Port 8080)      │         └──────────┘
                    └────────┬─────────┘
                             │
                             │ Ghi log & kiểm tra rule
                             │
                    ┌────────▼─────────┐
                    │  MySQL Database  │
                    │   (Port 3307)    │
                    └────────▲─────────┘
                             │
                    ┌────────┴─────────┐
                    │   Admin API      │◀────── Admin Web
                    │  (Port 8081)     │        (embedded)
                    └──────────────────┘
```

### Tech Stack

- **Backend**: Java 17, Spring Boot 3.3.5, Spring JDBC
- **Database**: MySQL 8.0
- **Frontend**: Vanilla JavaScript, HTML5, CSS3 (không cần Node.js)
- **Build Tool**: Apache Maven 3.9+
- **Container**: Docker & Docker Compose

### Tại sao Frontend chạy cùng port 8081?

Spring Boot có khả năng serve các file tĩnh (HTML/CSS/JS) từ thư mục `src/main/resources/static/`. Trong dự án này:

- Thư mục `admin-web/` chứa toàn bộ source code frontend
- Khi build Maven, các file này được tự động copy vào `admin-api/src/main/resources/static/`
- Khi truy cập `http://localhost:8081`, Spring Boot tự động serve file `index.html`
- Các API endpoint `/api/*` và static files cùng chạy trên một server

**Ưu điểm của pattern này:**
- Không cần thiết lập CORS
- Deploy đơn giản: chỉ cần 1 file JAR
- Phù hợp cho ứng dụng internal/admin tool
- Giảm độ phức tạp của infrastructure

## Tính năng (Features)

### 1. Quản lý Access Rules
- Tạo rule ALLOW/BLOCK theo:
  - IP client (hỗ trợ wildcard: `192.168.*`)
  - Target domain/IP
  - Port (1-65535)
  - Protocol (HTTP/HTTPS)
- Thiết lập priority (rule có priority cao hơn được áp dụng trước)
- Bật/tắt rule mà không cần xóa
- Tìm kiếm và lọc rule theo keyword và trạng thái

### 2. Connection Logging
- Ghi log tất cả kết nối đi qua proxy với thông tin:
  - Thời gian kết nối
  - IP client
  - Target và port
  - Protocol
  - Decision (ALLOW/BLOCK)
  - Rule ID đã khớp
  - Execution status (CONNECTED/BLOCKED/ERROR)
  - Error message (nếu có)
- Lọc log theo client IP, target, protocol, decision, trạng thái
- Lọc theo khoảng thời gian
- Phân trang và sắp xếp

### 3. Admin Dashboard
- Tổng quan hệ thống:
  - Tổng số rule, connection, client
  - Số request bị chặn
- Biểu đồ thống kê ALLOW/BLOCK/ERROR
- Top 10 target được truy cập nhiều nhất
- Connection logs gần đây
- Audit logs gần đây
- Trạng thái Proxy Server (khi bật Proxy Control API)

### 4. Client Monitoring
- Danh sách tất cả client IP đã kết nối
- Thống kê theo từng client:
  - Tổng request
  - Số request ALLOW/BLOCK/ERROR
  - Lần hoạt động cuối cùng
- Liên kết nhanh xem log của từng client

### 5. Audit Logging
- Ghi lại tất cả thao tác của admin:
  - Đăng nhập/đăng xuất
  - Tạo/sửa/xóa rule
  - Bật/tắt rule
  - Đổi mật khẩu
- Lưu username, action, entity type, entity ID, details và timestamp

### 6. Authentication & Authorization
- Đăng nhập bằng username/password
- Password được hash bằng BCrypt
- Session-based authentication (timeout 8 giờ)
- Tự động tạo tài khoản admin mặc định khi database trống

## Yêu cầu hệ thống (Requirements)

- **Java**: JDK 17 trở lên
- **Maven**: Apache Maven 3.9 trở lên
- **Docker**: Docker Desktop hoặc Docker Engine + Docker Compose
- **Trình duyệt**: Chrome, Firefox, Edge, Safari (phiên bản mới)
- **RAM**: Tối thiểu 2GB (khuyến nghị 4GB)
- **Disk**: Tối thiểu 1GB trống

## Khởi động nhanh (Quick Start)

### Bước 1: Clone repository

```powershell
git clone <repository-url>
cd NetworkProxySystem
```

### Bước 2: Khởi động MySQL với Docker Compose

```powershell
docker compose up -d
```

Lệnh này sẽ:
- Tải image MySQL 8.0 (nếu chưa có)
- Khởi động container `networkproxy-mysql`
- Tạo database `NetworkProxyDB`
- Tự động chạy scripts tạo bảng và indexes
- Expose port 3307 trên `127.0.0.1` (tránh conflict với MySQL local đang chạy ở cổng 3306)

Kiểm tra container đang chạy:

```powershell
docker ps
```

Bạn sẽ thấy:
```
CONTAINER ID   IMAGE       ... PORTS                    NAMES
xxxxxxxxxxxxx  mysql:8.0   ... 127.0.0.1:3307->3306/tcp  networkproxy-mysql
```

### Bước 3: Chạy Admin API từ IntelliJ IDEA

**Cách 1: Từ IntelliJ (Khuyến nghị)**

1. Mở IntelliJ IDEA
2. File → Open → chọn thư mục `NetworkProxySystem`
3. IntelliJ sẽ tự động detect Maven project
4. Đợi Maven download dependencies (xem progress ở góc dưới phải)
5. Mở file `admin-api/src/main/java/com/networkproxy/AdminApplication.java`
6. Click vào nút ▶ màu xanh bên cạnh `public static void main`
7. Chọn **Run 'AdminApplication.main()'**

**Cách 2: Từ command line**

```powershell
cd admin-api
mvn spring-boot:run
```

**Cách 3: Build JAR và chạy**

```powershell
cd admin-api
mvn clean package -DskipTests
java -jar target/admin-api-1.0-SNAPSHOT.jar
```

Khi thành công, bạn sẽ thấy log:

```
INFO  --- [main] com.zaxxer.hikari.HikariDataSource: HikariPool-1 - Starting...
INFO  --- [main] com.zaxxer.hikari.HikariDataSource: HikariPool-1 - Start completed.
WARN  --- [main] c.networkproxy.config.DataInitializer: Đã tạo tài khoản quản trị mặc định 'admin'. Hãy đổi mật khẩu sau khi đăng nhập.
INFO  --- [main] o.s.b.w.embedded.tomcat.TomcatWebServer: Tomcat started on port 8081 (http)
INFO  --- [main] com.networkproxy.AdminApplication: Started AdminApplication in X.XXX seconds
```

### Bước 4: Truy cập Dashboard

Mở trình duyệt và truy cập: **http://localhost:8081**

Đăng nhập với tài khoản mặc định:
- **Username**: `admin`
- **Password**: `admin123`

**Lưu ý quan trọng**: Sau khi đăng nhập lần đầu, hãy đổi mật khẩu ngay:
1. Click vào menu tài khoản (góc trên bên phải)
2. Chọn **Đổi mật khẩu**
3. Nhập mật khẩu cũ: `admin123`
4. Nhập mật khẩu mới (mạnh hơn)
5. Confirm và lưu

### Bước 5: (Tùy chọn) Chạy Proxy Server

Mở một terminal/PowerShell mới:

```powershell
cd proxy-server
mvn exec:java
```

Proxy sẽ lắng nghe tại `http://localhost:8080`

Để kiểm tra proxy hoạt động:

```powershell
# Windows
curl.exe -x http://localhost:8080 http://httpbin.org/get

# Linux/Mac
curl -x http://localhost:8080 http://httpbin.org/get
```

**Cấu hình proxy cho trình duyệt:**

- HTTP Proxy: `localhost:8080`
- HTTPS Proxy: `localhost:8080`
- Không dùng proxy cho: `localhost, 127.0.0.1`

## Cài đặt Database (Database Setup)

### Docker Compose (Khuyến nghị)

File `docker-compose.yml` đã được cấu hình sẵn cho máy 16 GB RAM / Docker Desktop WSL2 (~8 GB) / 20 logical CPUs:

```yaml
name: networkproxysystem

services:
  mysql:
    image: mysql:8.0
    container_name: networkproxy-mysql
    restart: unless-stopped
    environment:
      MYSQL_ROOT_PASSWORD: ${MYSQL_ROOT_PASSWORD:-123456}
      MYSQL_DATABASE: ${MYSQL_DATABASE:-NetworkProxyDB}
    command:
      - --character-set-server=utf8mb4
      - --collation-server=utf8mb4_unicode_ci
      - --innodb-buffer-pool-size=256M
      - --max-connections=80
      - --skip-name-resolve
    ports:
      - "127.0.0.1:3307:3306"
    volumes:
      - mysql_data:/var/lib/mysql
      - ./database/mysql-create-tables.sql:/docker-entrypoint-initdb.d/01-create-tables.sql:ro
      - ./database/mysql-indexes.sql:/docker-entrypoint-initdb.d/02-indexes.sql:ro
    deploy:
      resources:
        limits:
          cpus: "2.0"
          memory: 1024M
    # + healthcheck, logging rotation, stop_grace_period (xem file thật)

volumes:
  mysql_data:
    driver: local
```

Lưu ý:
- `database/mysql-indexes.sql` tương thích MySQL 8.0 (không dùng `CREATE INDEX IF NOT EXISTS` vì MySQL không hỗ trợ) và chạy lại nhiều lần vẫn an toàn.
- Nếu đã có volume dữ liệu cũ, có thể chạy lại script index thủ công:
  ```powershell
  Get-Content -Raw database/mysql-indexes.sql | docker exec -i networkproxy-mysql mysql -uroot -p123456
  ```
- Nếu nâng cấp từ bản cũ chưa có cột `DeviceName` / `MacAddress` trong `ConnectionLogs`, chạy migration (an toàn, idempotent):
  ```powershell
  Get-Content -Raw database/mysql-migrate-device-info.sql | docker exec -i networkproxy-mysql mysql -uroot -p123456
  ```
- Nếu nâng cấp từ bản cũ chưa có bảng đặt tên thủ công `DeviceAliases`, chạy migration (an toàn, idempotent):
  ```powershell
  Get-Content -Raw database/mysql-migrate-device-aliases.sql | docker exec -i networkproxy-mysql mysql -uroot -p123456
  ```

**Khởi động:**

```powershell
docker compose up -d
```

**Kiểm tra logs:**

```powershell
docker compose logs -f mysql
```

**Dừng:**

```powershell
docker compose down
```

**Reset database (xóa toàn bộ dữ liệu):**

```powershell
docker compose down -v
docker compose up -d
```

### Cài đặt thủ công (MySQL Standalone)

Nếu bạn đã có MySQL 8.0 cài sẵn:

**1. Tạo database:**

```sql
CREATE DATABASE NetworkProxyDB
  CHARACTER SET utf8mb4
  COLLATE utf8mb4_unicode_ci;
```

**2. Chạy script tạo bảng:**

```powershell
mysql -u root -p NetworkProxyDB < database/mysql-create-tables.sql
```

**3. Chạy script tạo indexes:**

```powershell
mysql -u root -p NetworkProxyDB < database/mysql-indexes.sql
```

**4. Cấu hình connection string:**

Nếu MySQL chạy ở port khác 3307, set biến môi trường:

```powershell
$env:NETWORK_PROXY_DB_URL = "jdbc:mysql://localhost:3306/NetworkProxyDB?useSSL=false&serverTimezone=UTC&allowPublicKeyRetrieval=true"
$env:NETWORK_PROXY_DB_USERNAME = "root"
$env:NETWORK_PROXY_DB_PASSWORD = "your_password"
```

### Database Schema

Dự án sử dụng 4 bảng chính:

#### 1. `AccessRules` - Lưu trữ các rule kiểm soát truy cập

| Cột | Kiểu | Mô tả |
|-----|------|-------|
| RuleId | BIGINT | Primary key, auto-increment |
| ClientIp | VARCHAR(45) | IP client (hỗ trợ wildcard `192.168.*`) |
| Target | VARCHAR(253) | Domain hoặc IP đích |
| TargetPort | INT | Port đích (1-65535) |
| Protocol | VARCHAR(8) | HTTP hoặc HTTPS |
| Action | VARCHAR(5) | ALLOW hoặc BLOCK |
| Priority | INT | Priority (số càng cao càng ưu tiên) |
| IsEnabled | TINYINT(1) | Trạng thái bật/tắt |
| CreatedAt | TIMESTAMP(3) | Thời gian tạo |
| UpdatedAt | TIMESTAMP(3) | Thời gian cập nhật |

#### 2. `ConnectionLogs` - Ghi log các kết nối

| Cột | Kiểu | Mô tả |
|-----|------|-------|
| LogId | BIGINT | Primary key, auto-increment |
| OccurredAt | TIMESTAMP(3) | Thời gian kết nối |
| ClientIp | VARCHAR(45) | IP client |
| DeviceName | VARCHAR(128) | Tên thiết bị client (reverse DNS PTR / NetBIOS / model từ User-Agent, nullable) |
| MacAddress | VARCHAR(32) | Địa chỉ MAC client (ARP/neighbor table, nullable) |
| Target | VARCHAR(253) | Target đích |
| TargetPort | INT | Port đích |
| Protocol | VARCHAR(8) | HTTP, HTTPS |
| Decision | VARCHAR(5) | ALLOW hoặc BLOCK |
| MatchedRuleId | BIGINT | ID của rule đã khớp (nullable) |
| ReasonCode | VARCHAR(64) | Lý do (RULE_MATCHED, DEFAULT_DENY, ...) |
| ExecutionStatus | VARCHAR(10) | CONNECTED, BLOCKED, ERROR |
| ErrorMessage | VARCHAR(1000) | Message lỗi (nếu có) |

> `proxy-server` tự phân giải `DeviceName` theo thứ tự: reverse DNS (PTR), NetBIOS node status (UDP 137), rồi model thiết bị trích từ header `User-Agent` của request HTTP/CONNECT (ví dụ `Dalvik/2.1.0 (Linux; U; Android 15; V2361A Build/...)` → `V2361A`). Model học được sẽ được ghi nhớ theo IP client để dùng cho các kết nối sau dù request không còn header đó. `MacAddress` lấy từ bảng ARP của hệ điều hành theo IP client; kết quả DNS/ARP được cache 60 giây. Một số điện thoại dùng MAC ngẫu nhiên (locally administered) và không công bố PTR/NetBIOS, nên tên thiết bị có thể để trống (`—`) nếu traffic không có User-Agent chứa model. Trên trang **Clients**, quản trị viên có thể bấm **Đặt tên** để gán tên thủ công (lưu ở bảng `DeviceAliases`); tên này ghi đè tên tự động trong **Clients**, **Connection Logs** và **Tổng quan** cho cả log cũ lẫn log mới của IP đó, và có thể xóa để quay lại tên tự động. Log cũ trước khi nâng cấp sẽ để trống (`—`) nếu chưa đặt tên thủ công.

#### 3. `AdminUsers` - Tài khoản quản trị

| Cột | Kiểu | Mô tả |
|-----|------|-------|
| UserId | BIGINT | Primary key, auto-increment |
| Username | VARCHAR(64) | Tên đăng nhập (unique) |
| PasswordHash | VARCHAR(100) | BCrypt hash của password |
| DisplayName | VARCHAR(128) | Tên hiển thị |
| IsEnabled | TINYINT(1) | Trạng thái active |
| CreatedAt | TIMESTAMP(3) | Ngày tạo |
| LastLoginAt | TIMESTAMP(3) | Lần đăng nhập cuối |

#### 4. `AdminAuditLogs` - Nhật ký thao tác admin

| Cột | Kiểu | Mô tả |
|-----|------|-------|
| AuditId | BIGINT | Primary key, auto-increment |
| UserId | BIGINT | ID user thực hiện (nullable) |
| Username | VARCHAR(64) | Username (snapshot) |
| Action | VARCHAR(32) | Loại thao tác (LOGIN, CREATE, UPDATE, ...) |
| EntityType | VARCHAR(32) | Loại entity (RULE, SESSION, ...) |
| EntityId | BIGINT | ID của entity (nullable) |
| Details | VARCHAR(1000) | Chi tiết bổ sung |
| CreatedAt | TIMESTAMP(3) | Thời gian |

#### 5. `DeviceAliases` - Tên thiết bị đặt thủ công

| Cột | Kiểu | Mô tả |
|-----|------|-------|
| ClientIp | VARCHAR(45) | Primary key, IP client được đặt tên |
| DisplayName | VARCHAR(128) | Tên hiển thị do quản trị viên đặt |
| UpdatedAt | TIMESTAMP(3) | Thời gian cập nhật |

> Tên thủ công được ưu tiên hơn `DeviceName` tự động khi Admin API trả về **Clients**, **Connection Logs** và **Tổng quan**. Dữ liệu gốc `ConnectionLogs.DeviceName` không bị sửa, nên khi xóa tên thủ công thiết bị sẽ quay lại hiển thị tên tự động (nếu có).

## Chạy các thành phần (Running Components)

### Admin API (Port 8081)

Admin API là thành phần trung tâm, cung cấp cả REST API và serve frontend.

#### Từ IntelliJ IDEA:

1. Mở project trong IntelliJ
2. Navigate tới `admin-api/src/main/java/com/networkproxy/AdminApplication.java`
3. Right-click → **Run 'AdminApplication.main()'**
4. Hoặc click nút ▶ màu xanh bên cạnh class

#### Từ command line:

```powershell
cd admin-api
mvn spring-boot:run
```

#### Build JAR và chạy standalone:

```powershell
cd admin-api
mvn clean package -DskipTests
java -jar target/admin-api-1.0-SNAPSHOT.jar
```

#### Giải thích: Tại sao frontend cũng chạy ở port 8081?

Spring Boot tự động serve các file static từ classpath location:
- `classpath:/static/`
- `classpath:/public/`
- `classpath:/resources/`
- `classpath:/META-INF/resources/`

Trong file `admin-api/pom.xml`, có cấu hình Maven resource plugin:

```xml
<resource>
    <directory>../admin-web</directory>
    <targetPath>static</targetPath>
    <filtering>false</filtering>
</resource>
```

Cấu hình này copy toàn bộ nội dung thư mục `admin-web/` vào `target/classes/static/` khi build.

**Kết quả:**
- `http://localhost:8081/` → serve `index.html` từ static/
- `http://localhost:8081/pages/dashboard.html` → serve file HTML
- `http://localhost:8081/css/style.css` → serve CSS
- `http://localhost:8081/js/app.js` → serve JavaScript
- `http://localhost:8081/api/*` → REST API endpoints

**Đây là pattern "Single-JAR deployment":**
- Toàn bộ ứng dụng (backend + frontend) đóng gói trong 1 file JAR
- Deploy đơn giản: chỉ cần `java -jar`
- Không cần web server riêng (nginx, Apache)
- Không cần setup CORS
- Phù hợp cho internal tools, admin panels, monitoring dashboards

#### Thông tin đăng nhập mặc định:

- **Username**: `admin`
- **Password**: `admin123`

Tài khoản này được tự động tạo bởi `DataInitializer` khi bảng `AdminUsers` trống.

#### Biến môi trường (Environment Variables):

| Biến | Mặc định | Mô tả |
|------|----------|-------|
| `NETWORK_PROXY_DB_URL` | `jdbc:mysql://localhost:3307/NetworkProxyDB?useSSL=false&serverTimezone=UTC&allowPublicKeyRetrieval=true` | JDBC connection string |
| `NETWORK_PROXY_DB_USERNAME` | `root` | MySQL username |
| `NETWORK_PROXY_DB_PASSWORD` | `123456` | MySQL password |
| `ADMIN_DEFAULT_USERNAME` | `admin` | Username tài khoản seed |
| `ADMIN_DEFAULT_PASSWORD` | `admin123` | Password tài khoản seed |
| `ADMIN_DEFAULT_DISPLAY_NAME` | `Quản trị viên` | Tên hiển thị |
| `PROXY_CONTROL_ENABLED` | `false` | Bật tính năng reload rule từ dashboard |
| `PROXY_CONTROL_URL` | `http://127.0.0.1:8082` | URL của Proxy Control API |
| `PROXY_CONTROL_TOKEN` | `dev-token-change-me` | Token xác thực |

**Ví dụ set biến môi trường:**

```powershell
# Windows PowerShell
$env:ADMIN_DEFAULT_PASSWORD = "MatKhauManhHon@123"
$env:PROXY_CONTROL_ENABLED = "true"
cd admin-api
mvn spring-boot:run
```

```bash
# Linux/Mac
export ADMIN_DEFAULT_PASSWORD="MatKhauManhHon@123"
export PROXY_CONTROL_ENABLED="true"
cd admin-api
mvn spring-boot:run
```

### Proxy Server (Port 8080)

Proxy Server là thành phần xử lý các kết nối từ client, kiểm tra rule và forward traffic.

#### Từ IntelliJ IDEA:

1. Mở project trong IntelliJ
2. Navigate tới `proxy-server/src/main/java/com/networkproxy/ProxyApplication.java`
3. Right-click → **Run 'ProxyApplication.main()'**

#### Từ command line:

```powershell
cd proxy-server
mvn exec:java
```

#### Build JAR và chạy:

```powershell
cd proxy-server
mvn clean package -DskipTests
java -cp target/proxy-server-1.0-SNAPSHOT.jar com.networkproxy.ProxyApplication
```

#### Kiểm tra proxy hoạt động:

**Test HTTP request:**

```powershell
# Windows
curl.exe -x http://localhost:8080 http://httpbin.org/get

# Linux/Mac
curl -x http://localhost:8080 http://httpbin.org/get
```

**Test HTTPS request:**

```powershell
curl.exe -x http://localhost:8080 https://httpbin.org/get
```

**Cấu hình proxy trong trình duyệt:**

**Chrome/Edge:**
1. Settings → System → Open your computer's proxy settings
2. Manual proxy setup:
   - HTTP proxy: `localhost:8080`
   - HTTPS proxy: `localhost:8080`
   - Bypass proxy: `localhost;127.0.0.1`

**Firefox:**
1. Settings → Network Settings
2. Manual proxy configuration:
   - HTTP Proxy: `localhost` Port: `8080`
   - HTTPS Proxy: `localhost` Port: `8080`
   - No Proxy for: `localhost, 127.0.0.1`

#### Biến môi trường:

Proxy Server đọc cấu hình từ `proxy-server/src/main/resources/application.properties` và có thể override bằng environment variables:

| Biến | Mặc định | Mô tả |
|------|----------|-------|
| `PROXY_PORT` | `8080` | Port lắng nghe |
| `PROXY_MAX_THREADS` | `50` | Số thread xử lý tối đa |
| `PROXY_CLIENT_TIMEOUT` | `60000` | Timeout phía client (ms) |
| `HTTPS_ENABLED` | `true` | Cho phép HTTPS CONNECT |
| `HTTPS_ALLOW_PRIVATE_DESTINATIONS` | `false` | Cho phép kết nối tới private IP |
| `NETWORK_PROXY_DB_ENABLED` | `true` | Bật kết nối database để đọc rules |
| `NETWORK_PROXY_DB_URL` | (giống Admin API) | JDBC URL |
| `NETWORK_PROXY_DB_USERNAME` | `root` | MySQL username |
| `NETWORK_PROXY_DB_PASSWORD` | `123456` | MySQL password |
| `PROXY_CONTROL_ENABLED` | `false` | Bật Control API |
| `PROXY_CONTROL_HOST` | `127.0.0.1` | Địa chỉ bind Control API |
| `PROXY_CONTROL_PORT` | `8082` | Port Control API |
| `PROXY_CONTROL_TOKEN` | `dev-token-change-me` | Token bảo vệ Control API |

#### Bật Proxy Control API (Tùy chọn):

Proxy Control API cho phép Admin API reload rules mà không cần restart Proxy Server.

**Bước 1:** Bật Control API ở Proxy Server:

```powershell
$env:PROXY_CONTROL_ENABLED = "true"
$env:PROXY_CONTROL_TOKEN = "my-secret-token-123"
cd proxy-server
mvn exec:java
```

**Bước 2:** Cấu hình Admin API:

```powershell
$env:PROXY_CONTROL_ENABLED = "true"
$env:PROXY_CONTROL_TOKEN = "my-secret-token-123"
cd admin-api
mvn spring-boot:run
```

**Lưu ý:** Token phải giống nhau ở cả 2 phía.

Khi bật Control API:
- Dashboard sẽ hiển thị trạng thái "Proxy online" hoặc "Proxy offline"
- Mỗi khi tạo/sửa/xóa rule, Admin API tự động gọi Proxy Server để reload
- Control API chỉ bind `127.0.0.1` (localhost only) để bảo mật

**Test Control API:**

```powershell
# Check status
curl.exe -H "X-Admin-Token: my-secret-token-123" http://127.0.0.1:8082/admin/stats

# Reload rules
curl.exe -X POST -H "X-Admin-Token: my-secret-token-123" http://127.0.0.1:8082/admin/reload
```

## Cấu trúc dự án (Project Structure)

```
NetworkProxySystem/
├── admin-api/                          # Spring Boot backend + serves frontend
│   ├── src/main/java/com/networkproxy/
│   │   ├── AdminApplication.java       # Main application entry point
│   │   ├── auth/                       # Authentication & authorization
│   │   │   ├── AdminPrincipal.java     # Logged-in user info
│   │   │   └── AuthInterceptor.java    # Session validation
│   │   ├── config/                     # Configuration classes
│   │   │   ├── AdminProperties.java    # Configuration properties
│   │   │   ├── DataInitializer.java    # Seed default admin user
│   │   │   ├── PasswordEncoderConfig.java # BCrypt encoder bean
│   │   │   └── WebConfig.java          # MVC configuration
│   │   ├── controller/                 # REST API controllers
│   │   │   ├── AuthController.java     # Login, logout, change password
│   │   │   ├── RuleController.java     # Access rules CRUD
│   │   │   ├── LogController.java      # Connection logs
│   │   │   ├── DashboardController.java # Dashboard stats
│   │   │   ├── ClientController.java   # Client monitoring
│   │   │   ├── AuditController.java    # Audit logs
│   │   │   └── HealthController.java   # Health check
│   │   ├── dto/                        # Data transfer objects
│   │   │   ├── RuleRequest.java
│   │   │   ├── RuleResponse.java
│   │   │   ├── LoginRequest.java
│   │   │   ├── AdminResponse.java
│   │   │   └── ...
│   │   ├── entity/                     # JPA/JDBC entities
│   │   │   ├── AccessRule.java
│   │   │   ├── ConnectionLog.java
│   │   │   ├── AdminUser.java
│   │   │   └── AuditLog.java
│   │   ├── exception/                  # Exception handling
│   │   │   ├── ErrorResponse.java
│   │   │   ├── GlobalExceptionHandler.java
│   │   │   └── ...
│   │   ├── repository/                 # Data access layer
│   │   │   ├── AccessRuleRepository.java
│   │   │   ├── ConnectionLogRepository.java
│   │   │   ├── AdminUserRepository.java
│   │   │   └── AuditLogRepository.java
│   │   └── service/                    # Business logic
│   │       ├── RuleService.java
│   │       ├── LogService.java
│   │       ├── AuthService.java
│   │       ├── AuditService.java
│   │       ├── DashboardService.java
│   │       └── ProxyControlService.java
│   ├── src/main/resources/
│   │   ├── application.properties      # Spring Boot configuration
│   │   └── static/                     # Frontend files (auto-copied from admin-web/)
│   │       ├── index.html
│   │       ├── pages/
│   │       ├── css/
│   │       └── js/
│   └── pom.xml                         # Maven dependencies
│
├── admin-web/                          # Frontend source (HTML/CSS/JS)
│   ├── index.html                      # Redirect to dashboard
│   ├── login.html                      # Login page (not used, replaced by index redirect)
│   ├── pages/
│   │   ├── dashboard.html              # Main dashboard
│   │   ├── rules.html                  # Access rules management
│   │   ├── logs.html                   # Connection logs
│   │   ├── clients.html                # Client monitoring
│   │   └── audit.html                  # Audit logs
│   ├── css/
│   │   ├── style.css                   # Main styles
│   │   └── components.css              # Component styles
│   └── js/
│       ├── api.js                      # API client wrapper
│       ├── auth.js                     # Authentication utilities
│       ├── utils.js                    # Utility functions
│       ├── dashboard.js                # Dashboard logic
│       ├── rules.js                    # Rules page logic
│       ├── logs.js                     # Logs page logic
│       ├── clients.js                  # Clients page logic
│       └── audit.js                    # Audit page logic
│
├── proxy-server/                       # Main proxy server (Java NIO)
│   ├── src/main/java/com/networkproxy/
│   │   ├── ProxyApplication.java       # Main entry point
│   │   ├── ProxyServer.java            # TCP proxy server
│   │   ├── ClientHandler.java          # Handle client connections
│   │   ├── rule/                       # Rule engine
│   │   ├── control/                    # Control API for admin
│   │   ├── database/                   # Database access
│   │   └── util/                       # Utilities
│   ├── src/main/resources/
│   │   └── application.properties      # Proxy configuration
│   └── pom.xml
│
├── database/                           # MySQL scripts
│   ├── mysql-create-tables.sql         # Create all tables
│   ├── mysql-indexes.sql               # Create indexes
│   ├── mysql-migrate-device-info.sql   # Add DeviceName / MacAddress columns to existing DB
│   └── mysql-migrate-device-aliases.sql # Add DeviceAliases table to existing DB
│
├── docker-compose.yml                  # MySQL container definition
├── .gitignore
└── README.md                           # This file
```

## API Endpoints

Base URL: `http://localhost:8081/api`

### Authentication

#### POST /api/auth/login
Đăng nhập vào hệ thống.

**Request:**
```json
{
  "username": "admin",
  "password": "admin123"
}
```

**Response:**
```json
{
  "userId": 1,
  "username": "admin",
  "displayName": "Quản trị viên",
  "isEnabled": true,
  "createdAt": "2024-01-01T00:00:00.000Z",
  "lastLoginAt": "2024-01-15T10:30:00.000Z"
}
```

#### POST /api/auth/logout
Đăng xuất và hủy session.

**Response:**
```json
{
  "message": "Đã đăng xuất"
}
```

#### GET /api/auth/me
Lấy thông tin user đang đăng nhập.

**Response:** Giống `/login`

#### POST /api/auth/change-password
Đổi mật khẩu.

**Request:**
```json
{
  "currentPassword": "admin123",
  "newPassword": "NewPassword@123"
}
```

**Response:**
```json
{
  "message": "Đã đổi mật khẩu"
}
```

### Access Rules

#### GET /api/rules
Lấy danh sách rules (có phân trang).

**Query params:**
- `q`: Keyword tìm kiếm (tìm trong Target)
- `enabled`: `true`/`false` - lọc theo trạng thái
- `page`: Số trang (bắt đầu từ 0)
- `size`: Số item/trang (mặc định 20)

**Response:**
```json
{
  "content": [
    {
      "ruleId": 1,
      "clientIp": "192.168.*",
      "target": "example.com",
      "targetPort": 443,
      "protocol": "HTTPS",
      "action": "ALLOW",
      "priority": 100,
      "isEnabled": true,
      "createdAt": "2024-01-01T00:00:00.000Z",
      "updatedAt": "2024-01-01T00:00:00.000Z"
    }
  ],
  "totalElements": 1,
  "totalPages": 1,
  "size": 20,
  "number": 0
}
```

#### GET /api/rules/{id}
Lấy thông tin chi tiết 1 rule.

#### POST /api/rules
Tạo rule mới.

**Request:**
```json
{
  "clientIp": "192.168.*",
  "target": "example.com",
  "targetPort": 443,
  "protocol": "HTTPS",
  "action": "ALLOW",
  "priority": 100
}
```

**Response:**
```json
{
  "rule": { ... },
  "message": "Đã tạo rule"
}
```

#### PUT /api/rules/{id}
Cập nhật rule.

**Request:** Giống POST

#### DELETE /api/rules/{id}
Xóa rule.

**Response:**
```json
{
  "message": "Đã xóa rule"
}
```

#### PATCH /api/rules/{id}/toggle
Bật/tắt rule.

**Request:**
```json
{
  "enabled": true
}
```

### Connection Logs

#### GET /api/logs
Lấy danh sách connection logs (có phân trang).

**Query params:**
- `clientIp`: Lọc theo IP
- `target`: Lọc theo target
- `protocol`: HTTP hoặc HTTPS
- `decision`: ALLOW hoặc BLOCK
- `status`: CONNECTED, BLOCKED, hoặc ERROR
- `fromDate`: ISO 8601 timestamp
- `toDate`: ISO 8601 timestamp
- `page`: Số trang
- `size`: Số item/trang

**Response:**
```json
{
  "content": [
    {
      "logId": 1,
      "occurredAt": "2024-01-15T10:30:00.000Z",
      "clientIp": "192.168.1.100",
      "target": "example.com",
      "targetPort": 443,
      "protocol": "HTTPS",
      "decision": "ALLOW",
      "matchedRuleId": 1,
      "reasonCode": "RULE_MATCHED",
      "executionStatus": "CONNECTED",
      "errorMessage": null
    }
  ],
  "totalElements": 100,
  "totalPages": 5,
  "size": 20,
  "number": 0
}
```

### Dashboard

#### GET /api/dashboard/summary
Lấy thống kê tổng quan.

**Response:**
```json
{
  "totalRules": 10,
  "totalConnections": 1234,
  "blockedCount": 56,
  "clientCount": 15,
  "decisionStats": {
    "ALLOW": 1100,
    "BLOCK": 56,
    "ERROR": 78
  },
  "topTargets": [
    { "target": "example.com", "count": 500 },
    { "target": "google.com", "count": 300 }
  ],
  "recentLogs": [ ... ],
  "recentAudits": [ ... ],
  "proxyControlStatus": {
    "enabled": true,
    "online": true,
    "activeClients": 5,
    "activeRules": 10
  }
}
```

### Clients

#### GET /api/clients
Lấy danh sách client IPs với thống kê.

**Response:**
```json
{
  "content": [
    {
      "clientIp": "192.168.1.100",
      "deviceName": "iQOO-Z9",
      "macAddress": "AA:1D:9B:ED:17:59",
      "totalRequests": 150,
      "allowCount": 140,
      "blockCount": 8,
      "errorCount": 2,
      "lastSeenAt": "2024-01-15T10:30:00.000Z"
    }
  ],
  "totalElements": 15,
  "totalPages": 1,
  "size": 50,
  "number": 0
}
```

### Audit Logs

#### GET /api/audit
Lấy audit logs (phân trang).

**Query params:**
- `page`: Số trang
- `size`: Số item/trang

**Response:**
```json
{
  "content": [
    {
      "auditId": 1,
      "userId": 1,
      "username": "admin",
      "action": "CREATE",
      "entityType": "RULE",
      "entityId": 5,
      "details": "Tạo rule ALLOW cho example.com:443",
      "createdAt": "2024-01-15T10:30:00.000Z"
    }
  ],
  "totalElements": 50,
  "totalPages": 3,
  "size": 20,
  "number": 0
}
```

### Health Check

#### GET /api/health
Kiểm tra API health.

**Response:**
```json
{
  "status": "UP",
  "timestamp": "2024-01-15T10:30:00.000Z"
}
```

## Cấu hình (Configuration)

### Admin API Configuration

File: `admin-api/src/main/resources/application.properties`

```properties
# Server
server.port=8081
server.servlet.session.timeout=8h
server.servlet.session.cookie.http-only=true
server.servlet.session.cookie.same-site=lax
server.servlet.session.cookie.name=NETWORK_PROXY_ADMIN_SESSION

# MySQL Database
spring.datasource.url=${NETWORK_PROXY_DB_URL:jdbc:mysql://localhost:3307/NetworkProxyDB?useSSL=false&serverTimezone=UTC&allowPublicKeyRetrieval=true}
spring.datasource.username=${NETWORK_PROXY_DB_USERNAME:root}
spring.datasource.password=${NETWORK_PROXY_DB_PASSWORD:123456}
spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver
spring.datasource.hikari.maximum-pool-size=10
spring.datasource.hikari.minimum-idle=1
spring.datasource.hikari.connection-timeout=10000

# Default admin account
admin.default-username=${ADMIN_DEFAULT_USERNAME:admin}
admin.default-password=${ADMIN_DEFAULT_PASSWORD:admin123}
admin.default-display-name=${ADMIN_DEFAULT_DISPLAY_NAME:Quản trị viên}

# Proxy Control Integration
proxy.control.enabled=${PROXY_CONTROL_ENABLED:false}
proxy.control.url=${PROXY_CONTROL_URL:http://127.0.0.1:8082}
proxy.control.token=${PROXY_CONTROL_TOKEN:dev-token-change-me}

# Logging
logging.level.com.networkproxy=INFO
```

**Các thuộc tính quan trọng:**

| Thuộc tính | Mặc định | Mô tả |
|-----------|----------|-------|
| `server.port` | `8081` | Port Admin API |
| `server.servlet.session.timeout` | `8h` | Session timeout |
| `spring.datasource.url` | MySQL localhost:3307 | JDBC connection string |
| `spring.datasource.username` | `root` | Database username |
| `spring.datasource.password` | `123456` | Database password |
| `spring.datasource.hikari.maximum-pool-size` | `10` | Số connection pool tối đa |
| `admin.default-username` | `admin` | Username tài khoản seed |
| `admin.default-password` | `admin123` | Password tài khoản seed |
| `admin.default-display-name` | `Quản trị viên` | Display name |
| `proxy.control.enabled` | `false` | Bật reload rules tự động |
| `proxy.control.url` | `http://127.0.0.1:8082` | URL Proxy Control API |
| `proxy.control.token` | `dev-token-change-me` | Token xác thực |

### Proxy Server Configuration

File: `proxy-server/src/main/resources/application.properties`

**Các thuộc tính chính:**

| Thuộc tính | Mặc định | Mô tả |
|-----------|----------|-------|
| `proxy.port` | `8080` | Port lắng nghe |
| `proxy.max-threads` | `50` | Số thread xử lý tối đa |
| `proxy.client-timeout` | `60000` | Client timeout (ms) |
| `https.enabled` | `true` | Cho phép HTTPS CONNECT |
| `https.allow-private-destinations` | `false` | Cho phép kết nối tới private IP |
| `proxy.control.enabled` | `false` | Bật Control API |
| `proxy.control.host` | `127.0.0.1` | Địa chỉ bind Control API |
| `proxy.control.port` | `8082` | Port Control API |
| `proxy.control.token` | `dev-token-change-me` | Token bảo vệ |

## Giải thích kiến trúc Frontend

### Tại sao Frontend chạy cùng port 8081?

Nhiều người thắc mắc: "Thường thì frontend chạy ở port riêng (3000, 4200, ...) còn backend ở port khác (8080, 8081), tại sao dự án này lại chạy chung?"

**Câu trả lời:**

Dự án này sử dụng pattern **"Embedded Frontend"** hoặc **"Single-JAR deployment"**, phổ biến trong:
- Internal tools
- Admin panels
- Monitoring dashboards
- Enterprise applications không public ra Internet

**Cách hoạt động:**

1. **Source code frontend** nằm trong thư mục `admin-web/` (HTML/CSS/JS thuần)
2. **Maven build plugin** copy toàn bộ nội dung `admin-web/` vào `admin-api/target/classes/static/`
3. **Spring Boot** tự động serve mọi file trong classpath `static/` như static resources
4. **Khi truy cập `http://localhost:8081/`**, Spring Boot:
   - Nhận request HTTP GET /
   - Check có controller mapping `/` không? → Không
   - Check có file `static/index.html` không? → Có
   - Serve file đó với `Content-Type: text/html`
5. **Browser** nhận HTML, parse và request các file liên quan:
   - `GET /css/style.css` → Spring Boot serve `static/css/style.css`
   - `GET /js/app.js` → Spring Boot serve `static/js/app.js`
6. **JavaScript gọi API** bằng `fetch('/api/rules')`:
   - Request tới cùng domain/port → không có CORS issue
   - Spring Boot route `/api/*` tới các Controller

**So sánh với pattern "Separate Frontend":**

| Đặc điểm | Embedded (dự án này) | Separate (React/Vue + backend riêng) |
|----------|----------------------|--------------------------------------|
| **Frontend tech** | HTML/CSS/JS thuần | React/Vue/Angular |
| **Build tool** | Không cần (hoặc Maven copy) | npm/webpack/vite |
| **Dev server** | Không cần | webpack-dev-server, vite dev |
| **Port dev** | 8081 (backend) | 3000 (frontend) + 8081 (backend) |
| **CORS trong dev** | Không cần | Cần proxy hoặc CORS config |
| **Deploy** | 1 file JAR | 2 phần (static files + JAR) hoặc 2 containers |
| **Phù hợp** | Internal tools, admin | Public-facing apps, complex UI |

**Ưu điểm:**
- ✅ Deploy đơn giản: chỉ cần `java -jar`
- ✅ Không cần setup CORS
- ✅ Không cần reverse proxy (nginx) cho routing
- ✅ Infrastructure đơn giản hơn
- ✅ Phù hợp cho team nhỏ, internal tools

**Nhược điểm:**
- ❌ Không dùng được framework frontend hiện đại (React/Vue) một cách tự nhiên
- ❌ Không có hot reload khi dev frontend (phải rebuild)
- ❌ Khó scale frontend và backend độc lập
- ❌ Không phù hợp cho public-facing apps với traffic cao

**Workflow phát triển:**

1. **Sửa frontend:** Edit file trong `admin-web/`
2. **Rebuild:** `mvn clean package` (Maven copy files mới)
3. **Restart:** Restart Spring Boot application
4. **Test:** Refresh browser

**Để có hot reload (tùy chọn):**

Sử dụng Spring Boot DevTools:

```xml
<!-- Thêm vào admin-api/pom.xml -->
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-devtools</artifactId>
    <optional>true</optional>
</dependency>
```

Khi sửa file trong `admin-web/`, copy thủ công hoặc dùng script:

```powershell
# watch-frontend.ps1
while ($true) {
    Copy-Item -Path "admin-web\*" -Destination "admin-api\target\classes\static\" -Recurse -Force
    Start-Sleep -Seconds 2
}
```

## Phát triển (Development)

### Thêm Access Rule mới

**Qua Dashboard:**
1. Login vào dashboard
2. Vào **Access Rules**
3. Click **+ Thêm rule**
4. Điền form và submit

**Qua API:**
```bash
curl -X POST http://localhost:8081/api/rules \
  -H "Content-Type: application/json" \
  -b "NETWORK_PROXY_ADMIN_SESSION=<cookie>" \
  -d '{
    "target": "github.com",
    "targetPort": 443,
    "protocol": "HTTPS",
    "action": "ALLOW",
    "priority": 100
  }'
```

**Lưu ý:** Cần cookie session từ `/api/auth/login`

### Thêm API Endpoint mới

**Ví dụ:** Tạo endpoint `/api/stats/daily`

**Bước 1:** Tạo DTO (nếu cần)

```java
// admin-api/src/main/java/com/networkproxy/dto/DailyStatsResponse.java
package com.networkproxy.dto;

public record DailyStatsResponse(
    String date,
    long totalConnections,
    long allowCount,
    long blockCount
) {}
```

**Bước 2:** Tạo Service method

```java
// admin-api/src/main/java/com/networkproxy/service/StatsService.java
package com.networkproxy.service;

import com.networkproxy.dto.DailyStatsResponse;
import com.networkproxy.repository.ConnectionLogRepository;
import org.springframework.stereotype.Service;
import java.util.List;

@Service
public class StatsService {
    private final ConnectionLogRepository logRepository;
    
    public StatsService(ConnectionLogRepository logRepository) {
        this.logRepository = logRepository;
    }
    
    public List<DailyStatsResponse> getDailyStats(int days) {
        // Implement logic
        return logRepository.getDailyStats(days);
    }
}
```

**Bước 3:** Tạo Controller

```java
// admin-api/src/main/java/com/networkproxy/controller/StatsController.java
package com.networkproxy.controller;

import com.networkproxy.dto.DailyStatsResponse;
import com.networkproxy.service.StatsService;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/stats")
public class StatsController {
    private final StatsService statsService;
    
    public StatsController(StatsService statsService) {
        this.statsService = statsService;
    }
    
    @GetMapping("/daily")
    public List<DailyStatsResponse> getDailyStats(
            @RequestParam(defaultValue = "7") int days
    ) {
        return statsService.getDailyStats(days);
    }
}
```

**Bước 4:** Test

```bash
curl http://localhost:8081/api/stats/daily?days=7
```

### Modify Frontend

**Ví dụ:** Thêm nút "Export CSV" vào trang Logs

**Bước 1:** Sửa HTML

```html
<!-- admin-web/pages/logs.html -->
<button class="btn btn-secondary" onclick="exportCSV()">
    📥 Export CSV
</button>
```

**Bước 2:** Thêm JavaScript

```javascript
// admin-web/js/logs.js
function exportCSV() {
    const logs = currentLogsData; // Giả sử đã có data
    const csv = convertToCSV(logs);
    downloadCSV(csv, 'connection-logs.csv');
}

function convertToCSV(data) {
    const headers = ['Time', 'Client IP', 'Target', 'Port', 'Protocol', 'Decision'];
    const rows = data.map(log => [
        log.occurredAt,
        log.clientIp,
        log.target,
        log.targetPort,
        log.protocol,
        log.decision
    ]);
    
    return [headers, ...rows]
        .map(row => row.join(','))
        .join('\n');
}

function downloadCSV(csv, filename) {
    const blob = new Blob([csv], { type: 'text/csv' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = filename;
    a.click();
}
```

**Bước 3:** Rebuild và test

```powershell
cd admin-api
mvn clean package -DskipTests
java -jar target/admin-api-1.0-SNAPSHOT.jar
```

**Bước 4:** Refresh browser và test nút Export

## Xử lý sự cố (Troubleshooting)

### Vấn đề: Cannot connect to database

**Triệu chứng:**
```
com.mysql.cj.jdbc.exceptions.CommunicationsException: Communications link failure
```

**Nguyên nhân:** MySQL container chưa chạy hoặc port sai

**Giải pháp:**

1. Kiểm tra container:
```powershell
docker ps
```

Nếu không thấy `networkproxy-mysql`:
```powershell
docker compose up -d
```

2. Kiểm tra logs:
```powershell
docker compose logs mysql
```

3. Kiểm tra port:
```powershell
# Windows
Test-NetConnection localhost -Port 3307

# Linux/Mac
nc -zv localhost 3307
```

4. Nếu port khác, update environment variable:
```powershell
$env:NETWORK_PROXY_DB_URL = "jdbc:mysql://localhost:3306/NetworkProxyDB?useSSL=false&serverTimezone=UTC&allowPublicKeyRetrieval=true"
```

### Vấn đề: Port 8081 already in use

**Triệu chứng:**
```
Port 8081 was already in use
```

**Giải pháp:**

**Option 1: Tìm và kill process đang chiếm port**

```powershell
# Windows
netstat -ano | findstr :8081
taskkill /PID <PID> /F

# Linux/Mac
lsof -i :8081
kill -9 <PID>
```

**Option 2: Đổi port**

```powershell
$env:SERVER_PORT = "8082"
cd admin-api
mvn spring-boot:run
```

Truy cập `http://localhost:8082`

### Vấn đề: Login failed

**Triệu chứng:** Nhập `admin/admin123` nhưng báo sai mật khẩu

**Nguyên nhân:**
- Password đã được đổi
- Database không có user nào (DataInitializer không chạy)

**Giải pháp:**

1. Kiểm tra user trong database:
```powershell
docker exec -it networkproxy-mysql mysql -uroot -p123456 NetworkProxyDB -e "SELECT Username, IsEnabled FROM AdminUsers;"
```

2. Nếu trống, restart Admin API để trigger DataInitializer:
```powershell
# Stop application (Ctrl+C)
# Start lại
cd admin-api
mvn spring-boot:run
```

3. Nếu vẫn không được, reset password bằng SQL:
```sql
-- Password mới: admin123
UPDATE AdminUsers 
SET PasswordHash = '$2a$10$KR8xCPEqmZNXULMZMZfJr.YCDfHhK6QIzUBjQhZu.5VRU7dGCGM0m'
WHERE Username = 'admin';
```

### Vấn đề: Proxy not working

**Triệu chứng:** Curl qua proxy timeout hoặc connection refused

**Giải pháp:**

1. Kiểm tra proxy server có chạy không:
```powershell
# Windows
Test-NetConnection localhost -Port 8080

# Linux/Mac
nc -zv localhost 8080
```

2. Kiểm tra logs của proxy-server console

3. Test với curl chi tiết:
```powershell
curl.exe -v -x http://localhost:8080 http://httpbin.org/get
```

4. Kiểm tra có rule ALLOW không:
   - Vào Dashboard → Access Rules
   - Nếu không có rule nào, tạo rule ALLOW catch-all:
     - Target: `*`
     - Port: `*`
     - Protocol: `HTTP`
     - Action: `ALLOW`
     - Priority: 1

### Vấn đề: Dashboard báo "Session expired" liên tục

**Nguyên nhân:** Session timeout hoặc cookie bị xóa

**Giải pháp:**

1. Clear browser cookies cho `localhost:8081`
2. Đăng nhập lại
3. Nếu vẫn bị, tăng session timeout:

```properties
# admin-api/src/main/resources/application.properties
server.servlet.session.timeout=24h
```

### Vấn đề: Proxy Control API trả 403 Forbidden

**Triệu chứng:** Dashboard hiển thị "Proxy offline" dù proxy-server đang chạy

**Nguyên nhân:** Token không khớp giữa admin-api và proxy-server

**Giải pháp:**

Đảm bảo cả 2 phía dùng cùng token:

```powershell
# Terminal 1: Proxy Server
$env:PROXY_CONTROL_ENABLED = "true"
$env:PROXY_CONTROL_TOKEN = "my-secret-token"
cd proxy-server
mvn exec:java

# Terminal 2: Admin API
$env:PROXY_CONTROL_ENABLED = "true"
$env:PROXY_CONTROL_TOKEN = "my-secret-token"
cd admin-api
mvn spring-boot:run
```

### Vấn đề: Frontend không hiển thị (404 Not Found)

**Nguyên nhân:** File trong `admin-web/` chưa được copy vào `static/`

**Giải pháp:**

1. Rebuild:
```powershell
cd admin-api
mvn clean package -DskipTests
```

2. Kiểm tra file đã có trong JAR:
```powershell
jar tf target/admin-api-1.0-SNAPSHOT.jar | findstr static
```

Phải thấy:
```
BOOT-INF/classes/static/index.html
BOOT-INF/classes/static/css/style.css
...
```

3. Nếu không có, check `pom.xml` có resource plugin đúng không

### Vấn đề: Maven build failed

**Triệu chứng:**
```
[ERROR] Failed to execute goal ...
```

**Giải pháp:**

1. Clean và rebuild:
```powershell
mvn clean install -DskipTests
```

2. Nếu lỗi download dependencies, check Internet connection hoặc Maven settings

3. Xóa `.m2/repository` cache và thử lại:
```powershell
Remove-Item -Recurse -Force "$env:USERPROFILE\.m2\repository\com\networkproxy"
mvn clean install
```

## Production Deployment

### Build Production JAR

```powershell
# Admin API
cd admin-api
mvn clean package -DskipTests
# Output: target/admin-api-1.0-SNAPSHOT.jar

# Proxy Server
cd proxy-server
mvn clean package -DskipTests
# Output: target/proxy-server-1.0-SNAPSHOT.jar
```

### Chạy Production

**Admin API:**

```bash
java -jar \
  -Xms512m -Xmx2g \
  -Dspring.profiles.active=prod \
  -DNETWORK_PROXY_DB_URL="jdbc:mysql://mysql-server:3306/NetworkProxyDB?useSSL=true" \
  -DNETWORK_PROXY_DB_USERNAME="networkproxy" \
  -DNETWORK_PROXY_DB_PASSWORD="StrongPassword123!" \
  -DADMIN_DEFAULT_PASSWORD="AdminStrongPass@2024" \
  -DPROXY_CONTROL_TOKEN="production-token-change-me" \
  admin-api-1.0-SNAPSHOT.jar
```

**Proxy Server:**

```bash
java -jar \
  -Xms256m -Xmx1g \
  -DNETWORK_PROXY_DB_URL="jdbc:mysql://mysql-server:3306/NetworkProxyDB?useSSL=true" \
  -DNETWORK_PROXY_DB_USERNAME="networkproxy" \
  -DNETWORK_PROXY_DB_PASSWORD="StrongPassword123!" \
  -DPROXY_CONTROL_ENABLED="true" \
  -DPROXY_CONTROL_TOKEN="production-token-change-me" \
  proxy-server-1.0-SNAPSHOT.jar
```

### Khuyến nghị bảo mật Production

#### 1. Đổi mật khẩu và token mặc định

**Trước khi deploy:**
- Đổi `ADMIN_DEFAULT_PASSWORD` khỏi `admin123`
- Đổi `PROXY_CONTROL_TOKEN` khỏi `dev-token-change-me`
- Đổi MySQL root password khỏi `123456`

#### 2. Tạo MySQL user riêng (không dùng root)

```sql
-- Trên MySQL server
CREATE USER 'networkproxy'@'%' IDENTIFIED BY 'StrongPassword123!';
GRANT SELECT, INSERT, UPDATE, DELETE ON NetworkProxyDB.* TO 'networkproxy'@'%';
FLUSH PRIVILEGES;
```

Update connection string:
```
jdbc:mysql://mysql-server:3306/NetworkProxyDB?useSSL=true
username: networkproxy
password: StrongPassword123!
```

#### 3. Bật SSL cho MySQL

```yaml
# docker-compose.yml (production)
services:
  mysql:
    command: --require_secure_transport=ON --ssl-ca=/etc/mysql/ca.pem --ssl-cert=/etc/mysql/server-cert.pem --ssl-key=/etc/mysql/server-key.pem
    volumes:
      - ./ssl-certs:/etc/mysql
```

Update JDBC URL:
```
jdbc:mysql://mysql-server:3306/NetworkProxyDB?useSSL=true&requireSSL=true
```

#### 4. Giới hạn network access

**Admin API:** Chỉ cho phép truy cập từ internal network:
```bash
# Bind specific IP thay vì 0.0.0.0
-Dserver.address=10.0.0.5
```

**Proxy Control API:** PHẢI bind localhost only:
```bash
-DPROXY_CONTROL_HOST=127.0.0.1
```

**MySQL:** Không expose port ra ngoài:
```yaml
# docker-compose.yml - KHÔNG có phần ports
services:
  mysql:
    # ports:  # Xóa dòng này
    #   - "3307:3306"
```

#### 5. Reverse Proxy với HTTPS

Dùng nginx hoặc Traefik để:
- Terminate SSL/TLS
- Rate limiting
- Request filtering

**Ví dụ nginx:**

```nginx
server {
    listen 443 ssl http2;
    server_name admin.networkproxy.internal;

    ssl_certificate /etc/nginx/ssl/cert.pem;
    ssl_certificate_key /etc/nginx/ssl/key.pem;

    location / {
        proxy_pass http://localhost:8081;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
    }

    # Rate limiting
    limit_req_zone $binary_remote_addr zone=adminapi:10m rate=10r/s;
    limit_req zone=adminapi burst=20;
}
```

#### 6. Monitoring và Logging

**Thêm vào application.properties:**

```properties
# Logging
logging.file.name=/var/log/networkproxy/admin-api.log
logging.file.max-size=10MB
logging.file.max-history=30
logging.level.com.networkproxy=INFO
logging.level.org.springframework.web=WARN
```

**Setup log rotation:**

```bash
# /etc/logrotate.d/networkproxy
/var/log/networkproxy/*.log {
    daily
    rotate 30
    compress
    delaycompress
    notifempty
    create 0640 networkproxy networkproxy
}
```

#### 7. Database Backup

**Script backup tự động:**

```bash
#!/bin/bash
# /opt/networkproxy/backup.sh

BACKUP_DIR="/backup/networkproxy"
DATE=$(date +%Y%m%d_%H%M%S)
FILENAME="networkproxy_$DATE.sql.gz"

docker exec networkproxy-mysql mysqldump \
  -u root -p123456 \
  --single-transaction \
  --routines \
  --triggers \
  NetworkProxyDB | gzip > "$BACKUP_DIR/$FILENAME"

# Giữ lại 30 ngày
find "$BACKUP_DIR" -name "networkproxy_*.sql.gz" -mtime +30 -delete
```

**Crontab:**

```cron
# Backup mỗi ngày lúc 2h sáng
0 2 * * * /opt/networkproxy/backup.sh
```

#### 8. Systemd Service

**Admin API:**

```ini
# /etc/systemd/system/networkproxy-admin.service
[Unit]
Description=NetworkProxy Admin API
After=network.target mysql.service

[Service]
Type=simple
User=networkproxy
Group=networkproxy
WorkingDirectory=/opt/networkproxy
ExecStart=/usr/bin/java -jar \
  -Xms512m -Xmx2g \
  -Dspring.profiles.active=prod \
  /opt/networkproxy/admin-api.jar
Restart=always
RestartSec=10

[Install]
WantedBy=multi-user.target
```

**Proxy Server:**

```ini
# /etc/systemd/system/networkproxy-server.service
[Unit]
Description=NetworkProxy Server
After=network.target mysql.service

[Service]
Type=simple
User=networkproxy
Group=networkproxy
WorkingDirectory=/opt/networkproxy
ExecStart=/usr/bin/java -jar \
  -Xms256m -Xmx1g \
  /opt/networkproxy/proxy-server.jar
Restart=always
RestartSec=10

[Install]
WantedBy=multi-user.target
```

**Enable và start:**

```bash
sudo systemctl daemon-reload
sudo systemctl enable networkproxy-admin
sudo systemctl enable networkproxy-server
sudo systemctl start networkproxy-admin
sudo systemctl start networkproxy-server
```

## Lưu ý bảo mật (Security Notes)

### ⚠️ Cảnh báo quan trọng

1. **Đổi mật khẩu admin mặc định** (`admin123`) ngay sau lần đăng nhập đầu tiên
2. **Đổi MySQL root password** khỏi `123456` trong production
3. **Đổi Proxy Control Token** khỏi `dev-token-change-me`
4. **Không expose port 8081 ra Internet** - đây là admin panel nội bộ
5. **Không expose port 8082** (Proxy Control API) ra ngoài localhost
6. **Không commit secrets vào Git** (passwords, tokens, private keys)

### Session Security

- Session timeout: 8 giờ (có thể điều chỉnh)
- Session cookie: `HttpOnly`, `SameSite=Lax`
- Session được invalidate khi logout
- Password được hash bằng BCrypt (cost factor 10)

### Database Security

- Dùng prepared statements (tránh SQL injection)
- Validate tất cả input từ client
- Foreign keys với `ON DELETE SET NULL` để tránh orphan records

### API Security

- Authentication required cho tất cả endpoints trừ `/api/auth/login` và `/api/health`
- Session-based authentication (không dùng JWT)
- CSRF protection: SameSite cookie
- Input validation với Bean Validation (@Valid)

### Proxy Security

- Proxy Control API chỉ bind `127.0.0.1` mặc định
- Token-based authentication cho Control API
- Validation target domain/IP để tránh SSRF
- Không cho phép kết nối tới private IP mặc định (có thể bật)

### Những gì CHƯA implement (cần bổ sung nếu dùng production)

- [ ] HTTPS/TLS cho Admin API (hiện chạy HTTP)
- [ ] Rate limiting cho API endpoints
- [ ] CSRF token (hiện chỉ dùng SameSite cookie)
- [ ] Multi-factor authentication (MFA)
- [ ] Role-based access control (tất cả admin có quyền như nhau)
- [ ] Audit log retention policy (hiện lưu vĩnh viễn)
- [ ] Database connection pooling tuning
- [ ] Metrics và monitoring (Prometheus/Grafana)

## Giấy phép (License)

Dự án chưa khai báo giấy phép cụ thể. Vui lòng liên hệ tác giả để biết thêm chi tiết.

## Liên hệ & Đóng góp (Contact & Contributing)

Nếu bạn gặp bug hoặc muốn đề xuất tính năng mới, vui lòng:
1. Tạo Issue trong repository
2. Mô tả chi tiết vấn đề hoặc tính năng
3. Attach logs và screenshots nếu có

Contributions are welcome! Please follow the existing code style and add tests for new features.

---

**Phiên bản README:** 1.0  
**Cập nhật lần cuối:** 2024-01-15  
**Dự án:** NetworkProxySystem  
**Tech Stack:** Java 17 + Spring Boot 3.3.5 + MySQL 8.0
