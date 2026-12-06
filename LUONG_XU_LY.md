# 📘 Luồng Xử Lý Chi Tiết - Network Proxy System

> **Tài liệu này giải thích TẤT CẢ luồng xử lý từ khi khởi động hệ thống đến khi client request được xử lý và log được ghi vào database.**

---

## 📑 Mục lục

1. [Luồng Khởi Động Hệ Thống](#1-luồng-khởi-động-hệ-thống)
2. [Luồng Client Kết Nối](#2-luồng-client-kết-nối)
3. [Luồng HTTP Request](#3-luồng-http-request)
4. [Luồng HTTPS Request (CONNECT)](#4-luồng-https-request-connect)
5. [Luồng Access Control (Kiểm Tra Rules)](#5-luồng-access-control-kiểm-tra-rules)
6. [Luồng Ghi Log](#6-luồng-ghi-log)
7. [Luồng Admin Dashboard](#7-luồng-admin-dashboard)
8. [Luồng Auto-Reload Rules](#8-luồng-auto-reload-rules)
9. [Sơ Đồ Tổng Quan](#9-sơ-đồ-tổng-quan)
10. [Data Flow Diagram](#10-data-flow-diagram)

---

## 1. Luồng Khởi Động Hệ Thống

### 1.1. ProxyApplication.main() - Entry Point

```
┌─────────────────────────────────────────────────────────────────────┐
│ STEP 1: Load Configuration                                          │
└─────────────────────────────────────────────────────────────────────┘
File: ProxyApplication.java → main()

Properties properties = loadProperties();
  → Đọc file: src/main/resources/application.properties
  → Parse các config:
     - proxy.port=8080
     - database.enabled=true
     - database.url=jdbc:mysql://localhost:3307/NetworkProxyDB
     - proxy.control.enabled=true
     - https.enabled=true
     - ssh.enabled=true

ProxyConfig config = loadConfig(properties);
  → Tạo object ProxyConfig:
     - port: 8080
     - maxThreads: 50
     - clientTimeout: 60000ms
     - upstreamConnectTimeout: 10000ms
     - httpsEnabled: true
     - sshEnabled: true

DatabaseConfig databaseConfig = DatabaseConfig.from(properties);
  → Tạo object DatabaseConfig:
     - enabled: true
     - url: jdbc:mysql://localhost:3307/NetworkProxyDB
     - username: root
     - password: 123456

ControlConfig controlConfig = ControlConfig.from(properties);
  → Tạo object ControlConfig:
     - enabled: true
     - host: 127.0.0.1
     - port: 8082
     - token: dev-token-change-me

┌─────────────────────────────────────────────────────────────────────┐
│ STEP 2: Initialize RuleManager                                      │
└─────────────────────────────────────────────────────────────────────┘

RuleManager ruleManager = new RuleManager(new RuleRepository(databaseConfig));
  
  → RuleRepository(databaseConfig):
     - Tạo connection pool tới MySQL
     - Test connection: SELECT 1
  
  → RuleManager constructor:
     - this.ruleLoader = repository::findEnabled
     - reload();  // ⭐ Load rules lần đầu
  
  → reload() method:
     - List<AccessRule> loadedRules = ruleLoader.load();
       → SQL: SELECT * FROM AccessRules WHERE IsEnabled = 1
       → Result: 
          Rule #3: facebook.com BLOCK Priority 9000
          Rule #4: fb.com BLOCK Priority 9000
          Rule #9: facebook.com BLOCK Priority 9000
          Rule #11: NULL→NULL ALLOW Priority 100
          Rule #12: NULL→NULL ALLOW Priority 100
     
     - Sort theo RULE_ORDER:
       1. Priority DESC (9000, 100)
       2. Specificity DESC (cụ thể hơn trước)
       3. BLOCK before ALLOW
       4. ID ASC
     
     - rules = activeRules;  // ⭐ Lưu vào memory
     
     - Console: "Loaded 5 active rules from database"

┌─────────────────────────────────────────────────────────────────────┐
│ STEP 3: Initialize AccessControlService                             │
└─────────────────────────────────────────────────────────────────────┘

AccessControlService accessControlService = new AccessControlService(ruleManager);
  → Inject ruleManager
  → Sẵn sàng để check access

┌─────────────────────────────────────────────────────────────────────┐
│ STEP 4: Initialize ConnectionLogger                                 │
└─────────────────────────────────────────────────────────────────────┘

ConnectionLogger connectionLogger = new ConnectionLogger(
    new LogRepository(databaseConfig)
);
  → LogRepository(databaseConfig):
     - Tạo connection pool tới MySQL
     - Sẵn sàng để insert logs

┌─────────────────────────────────────────────────────────────────────┐
│ STEP 5: Initialize ConnectionManager                                │
└─────────────────────────────────────────────────────────────────────┘

ConnectionManager connectionManager = new ConnectionManager(
    config,
    accessControlService,
    connectionLogger
);
  
  → Tạo ExecutorService:
     - Thread pool size: 50 (config.maxThreads)
     - Mỗi client sẽ được xử lý bởi 1 thread từ pool này
  
  → Tạo Set<Socket> activeClients:
     - ConcurrentHashMap.newKeySet()
     - Thread-safe để track các client đang kết nối
  
  → Tạo SocketManager:
     - Quản lý việc đóng socket một cách an toàn

┌─────────────────────────────────────────────────────────────────────┐
│ STEP 6: Initialize ProxyServer                                      │
└─────────────────────────────────────────────────────────────────────┘

ProxyServer proxyServer = new ProxyServer(config, connectionManager);
  → Inject config và connectionManager
  → Chưa start, chỉ tạo object

┌─────────────────────────────────────────────────────────────────────┐
│ STEP 7: Start ProxyControlServer                                    │
└─────────────────────────────────────────────────────────────────────┘

ProxyControlServer controlServer = startControlServer(
    controlConfig,
    ruleManager,
    connectionManager
);

if (controlConfig.enabled()) {  // true
    → ProxyControlServer controlServer = new ProxyControlServer(
          "127.0.0.1",
          8082,
          "dev-token-change-me",
          ruleManager,
          connectionManager
      );
    
    → Tạo HttpServer:
       - HttpServer.create(new InetSocketAddress("127.0.0.1", 8082), 0)
       - Backlog: 0 (default)
    
    → Tạo ExecutorService:
       - Thread pool size: 2
       - Daemon threads: true
    
    → Đăng ký 3 endpoints:
       - GET  /admin/health → handleHealth()
       - GET  /admin/stats → handleStats()
       - POST /admin/reload-rules → handleReload()
    
    → controlServer.start();
       - HttpServer.start()
       - Console: "Proxy Control API: http://127.0.0.1:8082"
}

┌─────────────────────────────────────────────────────────────────────┐
│ STEP 8: Register Shutdown Hook                                      │
└─────────────────────────────────────────────────────────────────────┘

Runtime.getRuntime().addShutdownHook(new Thread(() -> {
    System.out.println("\nDang tat Proxy Server...");
    proxyServer.stop();
    if (controlServer != null) {
        controlServer.close();
    }
    connectionManager.shutdown();
}));

→ Khi nhấn Ctrl+C hoặc kill process:
   1. Stop ProxyServer (đóng ServerSocket)
   2. Close ProxyControlServer (đóng HttpServer)
   3. Shutdown ConnectionManager (đóng tất cả client sockets, shutdown thread pool)

┌─────────────────────────────────────────────────────────────────────┐
│ STEP 9: Start ProxyServer (Main Loop)                               │
└─────────────────────────────────────────────────────────────────────┘

proxyServer.start();

→ File: ProxyServer.java → start()

serverSocket = new ServerSocket();
serverSocket.setReuseAddress(true);  // Cho phép reuse port ngay sau khi tắt
serverSocket.bind(new InetSocketAddress(config.getPort()));  // 8080

running = true;

Console:
"--------------------------------"
"      JAVA PROXY SERVER"
"--------------------------------"
"Proxy dang chay tai port: 8080"

while (running) {
    // ⭐ Chờ client kết nối (BLOCKING)
    Socket clientSocket = serverSocket.accept();
    
    clientSocket.setTcpNoDelay(true);  // Disable Nagle's algorithm
    
    Console: "Chap nhan ket noi tu: 192.168.2.230"
    
    // Chuyển cho ConnectionManager xử lý
    connectionManager.handleClient(clientSocket, config.getClientTimeout());
}

→ Hệ thống đã sẵn sàng nhận client requests!
```

### 1.2. Diagram: System Initialization

```
┌───────────────┐
│   main()      │
└───────┬───────┘
        │
        │ 1. Load properties
        ▼
┌────────────────────┐
│  ProxyConfig       │
│  DatabaseConfig    │
│  ControlConfig     │
└───────┬────────────┘
        │
        │ 2. Create RuleRepository
        ▼
┌────────────────────┐         ┌──────────────┐
│  RuleRepository    │────────>│    MySQL     │
│                    │  Query  │  AccessRules │
└───────┬────────────┘         └──────────────┘
        │
        │ 3. Create RuleManager
        ▼
┌────────────────────┐
│  RuleManager       │
│  - rules (memory)  │
│  - reload()        │
└───────┬────────────┘
        │
        │ 4. Create AccessControlService
        ▼
┌────────────────────────┐
│ AccessControlService   │
│ - ruleManager          │
│ - decide()             │
└───────┬────────────────┘
        │
        │ 5. Create ConnectionLogger
        ├────────────────────────────────┐
        │                                │
        ▼                                ▼
┌────────────────────┐         ┌──────────────┐
│ ConnectionLogger   │────────>│    MySQL     │
│ - logWriter        │  Insert │ConnectionLogs│
└───────┬────────────┘         └──────────────┘
        │
        │ 6. Create ConnectionManager
        ▼
┌───────────────────────────┐
│   ConnectionManager       │
│   - executorService (50)  │
│   - activeClients         │
│   - accessControlService  │
│   - connectionLogger      │
└───────┬───────────────────┘
        │
        │ 7. Create ProxyServer
        ▼
┌───────────────────────────┐
│      ProxyServer          │
│   - serverSocket (8080)   │
│   - connectionManager     │
└───────┬───────────────────┘
        │
        │ 8. Start Control Server
        ├──────────────────────────┐
        │                          │
        │                          ▼
        │               ┌────────────────────┐
        │               │ProxyControlServer  │
        │               │  - port 8082       │
        │               │  - endpoints:      │
        │               │    /admin/health   │
        │               │    /admin/stats    │
        │               │    /admin/reload   │
        │               └────────────────────┘
        │
        │ 9. Start main loop
        ▼
   ┌─────────────┐
   │ READY       │
   │ Listening   │
   │ Port 8080   │
   └─────────────┘
```

---

## 2. Luồng Client Kết Nối

### 2.1. ProxyServer.start() - Accept Loop

```
┌─────────────────────────────────────────────────────────────────────┐
│ ProxyServer - Main Thread (Listening Loop)                          │
└─────────────────────────────────────────────────────────────────────┘
File: ProxyServer.java

while (running) {
    
    // ⭐ BLOCKING - Chờ client kết nối
    Socket clientSocket = serverSocket.accept();
    
    // Client vừa kết nối!
    // clientSocket.getInetAddress() = 192.168.2.230
    // clientSocket.getPort() = 54321 (random port)
    
    clientSocket.setTcpNoDelay(true);
    
    Console: "Chap nhan ket noi tu: 192.168.2.230"
    
    // ⭐ Chuyển cho ConnectionManager xử lý (NON-BLOCKING)
    connectionManager.handleClient(clientSocket, 60000);
    
    // Main thread quay lại accept() để nhận client tiếp theo
}

┌─────────────────────────────────────────────────────────────────────┐
│ ConnectionManager.handleClient()                                    │
└─────────────────────────────────────────────────────────────────────┘
File: ConnectionManager.java

public void handleClient(Socket clientSocket, int clientTimeout) {
    
    // 1. Thêm vào danh sách active clients
    activeClients.add(clientSocket);
    
    // 2. ⭐ Tạo ClientHandler và submit vào thread pool
    executorService.execute(
        new ClientHandler(
            clientSocket,
            this,
            clientTimeout,  // 60000ms
            config,
            accessControlService,
            connectionLogger
        )
    );
    
    // Thread từ pool sẽ chạy ClientHandler.run()
}
```

### 2.2. ClientHandler.run() - Request Processing

```
┌─────────────────────────────────────────────────────────────────────┐
│ ClientHandler.run() - Worker Thread                                 │
└─────────────────────────────────────────────────────────────────────┘
File: ClientHandler.java

@Override
public void run() {
    
    String clientAddress = clientSocket.getInetAddress().getHostAddress();
    // clientAddress = "192.168.2.230"
    
    Console: "Client ket noi: 192.168.2.230"
    
    try {
        
        // 1. ⭐ Set timeout cho socket
        clientSocket.setSoTimeout(60000);  // 60 giây
        
        // 2. ⭐ Đọc request line để xác định protocol
        BufferedInputStream input = new BufferedInputStream(
            clientSocket.getInputStream()
        );
        
        input.mark(4096);  // Đánh dấu để có thể reset
        
        String requestLine = readRequestLine(input);
        // Ví dụ: "CONNECT www.google.com:443 HTTP/1.1"
        // Hoặc: "GET http://example.com/ HTTP/1.1"
        
        Console: "Request line: " + requestLine
        
        input.reset();  // Reset về đầu để handler đọc lại
        
        // 3. ⭐ Xác định protocol
        HandlerDispatcher.Protocol protocol;
        if (requestLine != null && 
            requestLine.regionMatches(true, 0, "CONNECT ", 0, 8)) {
            protocol = Protocol.HTTPS;
        } else {
            protocol = Protocol.HTTP;
        }
        
        Console: "Protocol: " + protocol  // HTTPS hoặc HTTP
        
        // 4. ⭐ Dispatch tới handler tương ứng
        dispatcher.dispatch(protocol, clientSocket, input);
        
    } catch (SocketTimeoutException e) {
        Console: "Client timeout: 192.168.2.230"
        
    } catch (IOException e) {
        System.err.println("Loi Client " + clientAddress + ": " + 
            e.getClass().getSimpleName() + " - " + e.getMessage());
        e.printStackTrace();
        
    } finally {
        
        Console: "Client ngat ket noi: 192.168.2.230"
        
        // 5. ⭐ Cleanup
        connectionManager.removeClient(clientSocket);
        // → activeClients.remove(clientSocket)
        // → socketManager.closeSocket(clientSocket)
    }
}

private String readRequestLine(BufferedInputStream input) throws IOException {
    StringBuilder line = new StringBuilder();
    int value;
    
    // Đọc từng byte cho đến khi gặp \n
    while ((value = input.read()) != -1) {
        if (value == '\n') {
            // Bỏ \r nếu có
            if (line.length() > 0 && line.charAt(line.length() - 1) == '\r') {
                line.setLength(line.length() - 1);
            }
            return line.toString();
        }
        
        // Giới hạn 4095 ký tự
        if (line.length() >= 4095) {
            return null;
        }
        
        line.append((char) value);
    }
    
    return line.length() == 0 ? null : line.toString();
}
```

### 2.3. Diagram: Client Connection Flow

```
┌────────────────┐
│     Phone      │
│  192.168.2.230 │
└───────┬────────┘
        │
        │ TCP SYN
        │ → 192.168.2.5:8080
        ▼
┌───────────────────────────┐
│    ProxyServer            │
│    Main Thread            │
│    serverSocket.accept()  │
└───────┬───────────────────┘
        │
        │ accept() returns Socket
        │ clientSocket = 192.168.2.230:54321
        ▼
┌───────────────────────────┐
│   ConnectionManager       │
│   handleClient()          │
└───────┬───────────────────┘
        │
        │ 1. activeClients.add(socket)
        │ 2. executorService.execute(ClientHandler)
        ▼
┌───────────────────────────────────┐
│    Thread Pool (50 threads)       │
│    ┌──────────────────────┐       │
│    │  ClientHandler.run() │       │
│    └──────────┬───────────┘       │
└───────────────┼───────────────────┘
                │
                │ Read request line
                ▼
         ┌──────────────┐
         │ Request Line │
         │   Parse      │
         └──────┬───────┘
                │
       ┌────────┴────────┐
       │                 │
   "CONNECT"?        "GET/POST/..."?
       │                 │
       ▼                 ▼
  ┌─────────┐      ┌──────────┐
  │  HTTPS  │      │   HTTP   │
  │ Handler │      │ Handler  │
  └─────────┘      └──────────┘
```

---

## 3. Luồng HTTP Request

### 3.1. HttpHandler.handle() - Full Flow

```
┌─────────────────────────────────────────────────────────────────────┐
│ HttpHandler.handle() - Worker Thread                                │
└─────────────────────────────────────────────────────────────────────┘
File: HttpHandler.java

@Override
public void handle(Socket clientSocket, BufferedInputStream input) 
    throws IOException {
    
    String clientAddress = clientSocket.getInetAddress().getHostAddress();
    OutputStream clientOutput = clientSocket.getOutputStream();
    
    Console: "[HTTP] Processing HTTP request from " + clientAddress
    
    // ═══════════════════════════════════════════════════════════════
    // STEP 1: Read HTTP request headers
    // ═══════════════════════════════════════════════════════════════
    
    byte[] headerBytes = readHeaders(input);
    // Đọc cho đến khi gặp \r\n\r\n (blank line)
    
    if (headerBytes == null) {
        Console: "[HTTP] No headers received"
        return;
    }
    
    String headerBlock = new String(headerBytes, StandardCharsets.ISO_8859_1);
    String[] lines = headerBlock.split("\r\n", -1);
    
    // lines[0] = "GET http://example.com/path HTTP/1.1"
    // lines[1] = "Host: example.com"
    // lines[2] = "User-Agent: Mozilla/5.0 ..."
    // ...
    
    if (lines.length == 0 || lines[0].isBlank()) {
        sendError(clientOutput, 400, "Bad Request");
        return;
    }
    
    String requestLine = lines[0];
    // "GET http://example.com/path HTTP/1.1"
    
    String[] parts = requestLine.split(" ", 3);
    if (parts.length != 3) {
        sendError(clientOutput, 400, "Malformed request line");
        return;
    }
    
    String method = parts[0];           // "GET"
    String requestTarget = parts[1];    // "http://example.com/path"
    String httpVersion = parts[2];      // "HTTP/1.1"
    
    // ═══════════════════════════════════════════════════════════════
    // STEP 2: Parse target URL
    // ═══════════════════════════════════════════════════════════════
    
    URI targetUri = resolveTarget(requestTarget, lines);
    // targetUri.getHost() = "example.com"
    // targetUri.getPort() = 80 (default for HTTP)
    // targetUri.getPath() = "/path"
    
    String targetHost = targetUri.getHost();
    int targetPort = targetUri.getPort() > 0 
        ? targetUri.getPort() 
        : 80;
    
    Console: "[HTTP] Target: " + targetHost + ":" + targetPort
    
    // ═══════════════════════════════════════════════════════════════
    // STEP 3: Access Control Check
    // ═══════════════════════════════════════════════════════════════
    
    AccessControlService.AccessRequest accessRequest = 
        new AccessControlService.AccessRequest(
            clientAddress,          // "192.168.2.230"
            targetHost,             // "example.com"
            isIpLiteral(targetHost) ? targetHost : null,
            targetPort,             // 80
            "HTTP"
        );
    
    AccessControlService.AccessDecision decision = 
        accessControlService.decide(accessRequest);
    
    Long ruleId = decision.matchedRule() != null 
        ? decision.matchedRule().id() 
        : null;
    
    Console: "[HTTP] Access decision: " + decision.action() + 
        " (rule " + ruleId + ")"
    
    // ═══════════════════════════════════════════════════════════════
    // STEP 4: Handle BLOCK decision
    // ═══════════════════════════════════════════════════════════════
    
    if (decision.action() == AccessRule.Action.BLOCK) {
        
        Console: "[HTTP] BLOCKED by rule - sending 403"
        
        // Ghi log
        connectionLogger.log(
            accessRequest,
            decision,
            ConnectionLog.ExecutionStatus.BLOCKED,
            null
        );
        // → INSERT INTO ConnectionLogs (...) VALUES (...)
        
        // Trả về 403 Forbidden
        sendError(clientOutput, 403, "Forbidden");
        
        return;  // ⭐ Kết thúc, không forward request
    }
    
    // ═══════════════════════════════════════════════════════════════
    // STEP 5: Connect to upstream server (ALLOW)
    // ═══════════════════════════════════════════════════════════════
    
    Console: "[HTTP] Connecting to upstream..."
    
    Socket remoteSocket = new Socket();
    
    try {
        remoteSocket.connect(
            new InetSocketAddress(targetHost, targetPort),
            10000  // connect timeout 10s
        );
        
        Console: "[HTTP] Connected to upstream successfully"
        
    } catch (IOException e) {
        Console: "[HTTP] Failed to connect to upstream"
        
        // Ghi log lỗi
        connectionLogger.log(
            accessRequest,
            decision,
            ConnectionLog.ExecutionStatus.ERROR,
            "Failed to connect to upstream: " + e.getMessage()
        );
        
        sendError(clientOutput, 502, "Bad Gateway");
        return;
    }
    
    // ═══════════════════════════════════════════════════════════════
    // STEP 6: Forward HTTP request to upstream
    // ═══════════════════════════════════════════════════════════════
    
    OutputStream remoteOutput = remoteSocket.getOutputStream();
    
    writeRequest(
        remoteOutput,
        method,                    // "GET"
        targetUri.getPath(),       // "/path"
        httpVersion,               // "HTTP/1.1"
        lines                      // HTTP headers
    );
    
    // ⭐ Viết request line
    // GET /path HTTP/1.1\r\n
    
    // ⭐ Viết headers (bỏ hop-by-hop headers)
    // Host: example.com\r\n
    // User-Agent: ...\r\n
    // \r\n
    
    // ⭐ Nếu có body (POST/PUT), copy từ input → remoteOutput
    long contentLength = getContentLength(lines);
    if (contentLength > 0) {
        byte[] buffer = new byte[8192];
        long remaining = contentLength;
        while (remaining > 0) {
            int toRead = (int) Math.min(buffer.length, remaining);
            int read = input.read(buffer, 0, toRead);
            if (read == -1) break;
            remoteOutput.write(buffer, 0, read);
            remaining -= read;
        }
    }
    
    remoteOutput.flush();
    Console: "[HTTP] Request forwarded"
    
    // ═══════════════════════════════════════════════════════════════
    // STEP 7: Relay response from upstream to client
    // ═══════════════════════════════════════════════════════════════
    
    Console: "[HTTP] Relaying response..."
    
    relayResponse(remoteSocket, clientOutput);
    
    // ⭐ Đọc response từ upstream
    // HTTP/1.1 200 OK\r\n
    // Content-Type: text/html\r\n
    // Content-Length: 1234\r\n
    // \r\n
    // <html>...</html>
    
    // ⭐ Forward response tới client
    
    Console: "[HTTP] Response relayed"
    
    // ═══════════════════════════════════════════════════════════════
    // STEP 8: Log successful connection
    // ═══════════════════════════════════════════════════════════════
    
    connectionLogger.log(
        accessRequest,
        decision,
        ConnectionLog.ExecutionStatus.CONNECTED,
        null
    );
    // → INSERT INTO ConnectionLogs
    //   (Timestamp, ClientIp, Target, TargetPort, Protocol,
    //    Action, MatchedRuleId, Reason, ExecutionStatus)
    //   VALUES
    //   ('2024-12-06 10:30:45', '192.168.2.230', 'example.com', 80,
    //    'HTTP', 'ALLOW', 11, 'RULE_MATCH', 'CONNECTED')
    
    Console: "[HTTP] Request completed"
    
    // ═══════════════════════════════════════════════════════════════
    // STEP 9: Cleanup
    // ═══════════════════════════════════════════════════════════════
    
    remoteSocket.close();
}
```

### 3.2. Diagram: HTTP Request Flow

```
┌───────────────┐
│     Phone     │
│ 192.168.2.230 │
└───────┬───────┘
        │
        │ GET http://example.com/ HTTP/1.1
        │ Host: example.com
        │ User-Agent: ...
        ▼
┌────────────────────────────┐
│   ClientHandler            │
│   Protocol = HTTP          │
└───────┬────────────────────┘
        │
        │ dispatch(HTTP)
        ▼
┌────────────────────────────────────────────────────────────────┐
│                      HttpHandler                               │
├────────────────────────────────────────────────────────────────┤
│                                                                │
│  STEP 1: Read headers                                          │
│  ┌──────────────────────┐                                      │
│  │ BufferedInputStream  │                                      │
│  │ readHeaders()        │                                      │
│  └──────────┬───────────┘                                      │
│             │                                                  │
│  STEP 2: Parse target                                          │
│  ┌──────────▼───────────┐                                      │
│  │ URI targetUri        │                                      │
│  │ host: example.com    │                                      │
│  │ port: 80             │                                      │
│  └──────────┬───────────┘                                      │
│             │                                                  │
│  STEP 3: Access Control                                        │
│  ┌──────────▼─────────────────────────┐                        │
│  │ accessControlService.decide()      │                        │
│  │ → Loop qua rules                   │                        │
│  │ → Match rule #11 (NULL→NULL ALLOW) │                        │
│  │ → Decision: ALLOW                  │                        │
│  └──────────┬─────────────────────────┘                        │
│             │                                                  │
│          ALLOW?                                                │
│             │ YES                                              │
│  STEP 4: Connect to upstream                                   │
│  ┌──────────▼───────────┐                                      │
│  │ Socket remoteSocket  │                                      │
│  │ connect(            │                                      │
│  │   example.com:80    │───────┐                              │
│  │ )                   │       │                              │
│  └──────────┬───────────┘       │                              │
│             │                   │                              │
│  STEP 5: Forward request        │                              │
│  ┌──────────▼───────────┐       │                              │
│  │ writeRequest()       │       │                              │
│  │ GET / HTTP/1.1       │───────┤                              │
│  │ Host: example.com    │       │                              │
│  └──────────┬───────────┘       │                              │
│             │                   │                              │
│  STEP 6: Relay response         │                              │
│  ┌──────────▼───────────┐       │                              │
│  │ relayResponse()      │◄──────┤                              │
│  │ Read from upstream   │       │                              │
│  │ Write to client      │       │                              │
│  └──────────┬───────────┘       │                              │
│             │                   │                              │
│  STEP 7: Log                    │                              │
│  ┌──────────▼─────────────────┐ │                              │
│  │ connectionLogger.log()     │ │                              │
│  │ ExecutionStatus: CONNECTED │ │                              │
│  └──────────┬─────────────────┘ │                              │
│             │                   │                              │
│          ┌──▼────────┐          │                              │
│          │  MySQL    │          │                              │
│          │INSERT INTO│          │                              │
│          │Connection │          │                              │
│          │   Logs    │          │                              │
│          └───────────┘          │                              │
└─────────────────────────────────┼──────────────────────────────┘
                                  │
                                  ▼
                        ┌──────────────────┐
                        │  example.com:80  │
                        │  Upstream Server │
                        └──────────────────┘
```

---

## 4. Luồng HTTPS Request (CONNECT)

### 4.1. HttpsHandler.handle() - Full Flow

```
┌─────────────────────────────────────────────────────────────────────┐
│ HttpsHandler.handle() - Worker Thread                               │
└─────────────────────────────────────────────────────────────────────┘
File: HttpsHandler.java

@Override
public void handle(Socket clientSocket, BufferedInputStream input)
    throws IOException {
    
    String clientAddress = clientSocket.getInetAddress().getHostAddress();
    OutputStream output = clientSocket.getOutputStream();
    
    Console: "[HTTPS] Processing CONNECT from " + clientAddress
    
    // ═══════════════════════════════════════════════════════════════
    // STEP 1: Check HTTPS enabled
    // ═══════════════════════════════════════════════════════════════
    
    if (!enabled) {  // config: https.enabled
        Console: "[HTTPS] HTTPS disabled - sending 403"
        sendError(output, 403, "HTTPS proxy is disabled");
        return;
    }
    
    // ═══════════════════════════════════════════════════════════════
    // STEP 2: Read CONNECT request headers
    // ═══════════════════════════════════════════════════════════════
    
    byte[] headerBytes = readHeaders(input);
    // Đọc cho đến khi gặp \r\n\r\n
    
    if (headerBytes == null) {
        Console: "[HTTPS] No headers received"
        return;
    }
    
    String headerBlock = new String(headerBytes, StandardCharsets.ISO_8859_1);
    String[] lines = headerBlock.split("\r\n", -1);
    
    // lines[0] = "CONNECT www.google.com:443 HTTP/1.1"
    // lines[1] = "Host: www.google.com:443"
    // lines[2] = "Proxy-Connection: keep-alive"
    // ...
    
    if (lines.length == 0 || lines[0].isBlank()) {
        throw new HttpsException(400, "Invalid CONNECT request");
    }
    
    String requestLine = lines[0];
    // "CONNECT www.google.com:443 HTTP/1.1"
    
    // ═══════════════════════════════════════════════════════════════
    // STEP 3: Parse CONNECT request
    // ═══════════════════════════════════════════════════════════════
    
    ConnectRequest request = parser.parse(requestLine);
    // request.host() = "www.google.com"
    // request.port() = 443
    
    Console: "[HTTPS] Target: " + request.host() + ":" + request.port()
    
    // ═══════════════════════════════════════════════════════════════
    // STEP 4: Access Control Check
    // ═══════════════════════════════════════════════════════════════
    
    AccessControlService.AccessRequest accessRequest = 
        new AccessControlService.AccessRequest(
            clientSocket.getInetAddress().getHostAddress(),  // "192.168.2.230"
            request.host(),                                   // "www.google.com"
            isIpLiteral(request.host()) ? request.host() : null,
            request.port(),                                   // 443
            "HTTPS"
        );
    
    AccessControlService.AccessDecision decision = 
        accessControlService.decide(accessRequest);
    
    Long ruleId = decision.matchedRule() != null 
        ? decision.matchedRule().id() 
        : null;
    
    Console: "[HTTPS] Access decision: " + decision.action() + 
        " (rule " + ruleId + ")"
    
    // ═══════════════════════════════════════════════════════════════
    // STEP 5: Handle BLOCK decision
    // ═══════════════════════════════════════════════════════════════
    
    if (decision.action() == AccessRule.Action.BLOCK) {
        
        Console: "[HTTPS] BLOCKED by rule - sending 403"
        
        // Ghi log
        connectionLogger.log(
            accessRequest,
            decision,
            ConnectionLog.ExecutionStatus.BLOCKED,
            null
        );
        // → INSERT INTO ConnectionLogs
        
        // Trả về 403 Forbidden
        sendError(output, 403, "Forbidden");
        
        return;  // ⭐ Kết thúc, không tạo tunnel
    }
    
    // ═══════════════════════════════════════════════════════════════
    // STEP 6: Connect to upstream server (ALLOW)
    // ═══════════════════════════════════════════════════════════════
    
    Console: "[HTTPS] Connecting to upstream..."
    
    Socket upstream;
    try {
        upstream = tunnelManager.connect(request);
        // → new Socket()
        // → upstream.connect(
        //     new InetSocketAddress(request.host(), request.port()),
        //     10000  // timeout
        //   )
        
        Console: "[HTTPS] Connected to upstream successfully"
        
    } catch (HttpsException e) {
        Console: "[HTTPS] HttpsException: " + e.getMessage()
        
        connectionLogger.log(
            accessRequest,
            decision,
            ConnectionLog.ExecutionStatus.ERROR,
            "HTTPS tunnel setup failed"
        );
        
        throw e;
        
    } catch (IOException e) {
        Console: "[HTTPS] IOException: " + e.getMessage()
        
        connectionLogger.log(
            accessRequest,
            decision,
            ConnectionLog.ExecutionStatus.ERROR,
            "HTTPS tunnel setup failed"
        );
        
        sendError(output, 502, "Unable to connect to destination");
        return;
    }
    
    // ═══════════════════════════════════════════════════════════════
    // STEP 7: Send "200 Connection Established"
    // ═══════════════════════════════════════════════════════════════
    
    try (upstream) {
        
        writeEstablished(output);
        // → Gửi về client:
        //   HTTP/1.1 200 Connection Established\r\n
        //   \r\n
        
        output.flush();
        
        Console: "[HTTPS] Sent 200 Connection Established"
        
        // ═══════════════════════════════════════════════════════════
        // STEP 8: Log successful connection
        // ═══════════════════════════════════════════════════════════
        
        connectionLogger.log(
            accessRequest,
            decision,
            ConnectionLog.ExecutionStatus.CONNECTED,
            null
        );
        // → INSERT INTO ConnectionLogs
        //   (Timestamp, ClientIp, Target, TargetPort, Protocol,
        //    Action, MatchedRuleId, Reason, ExecutionStatus)
        //   VALUES
        //   ('2024-12-06 10:30:45', '192.168.2.230', 'www.google.com', 443,
        //    'HTTPS', 'ALLOW', 11, 'RULE_MATCH', 'CONNECTED')
        
        // ═══════════════════════════════════════════════════════════
        // STEP 9: Start bidirectional relay (TUNNEL)
        // ═══════════════════════════════════════════════════════════
        
        Console: "[HTTPS] Starting relay..."
        
        tunnelManager.relay(clientSocket, upstream);
        
        // ⭐ Tạo 2 threads:
        //    Thread 1: Client → Upstream
        //    Thread 2: Upstream → Client
        
        // ⭐ Client gửi TLS ClientHello → Upstream
        // ⭐ Upstream gửi TLS ServerHello → Client
        // ⭐ TLS handshake hoàn thành
        // ⭐ Encrypted data flow qua proxy (proxy không decrypt)
        
        // ⭐ Khi một bên đóng connection → thread tương ứng kết thúc
        // ⭐ Khi cả 2 threads kết thúc → relay() return
        
        Console: "[HTTPS] Relay completed"
    }
}
```

### 4.2. HTTPS Tunnel Relay Details

```
┌─────────────────────────────────────────────────────────────────────┐
│ HttpsTunnelManager.relay()                                          │
└─────────────────────────────────────────────────────────────────────┘
File: HttpsTunnelManager.java

public void relay(Socket clientSocket, Socket upstreamSocket) 
    throws IOException, InterruptedException {
    
    // ⭐ Tạo 2 threads để relay data bidirectional
    
    ExecutorService executor = Executors.newFixedThreadPool(2);
    
    try {
        
        // Thread 1: Client → Upstream
        Future<?> clientToUpstream = executor.submit(() -> {
            try {
                dataRelay.relay(
                    clientSocket.getInputStream(),
                    upstreamSocket.getOutputStream()
                );
                // ⭐ Read từ client, write vào upstream
                // ⭐ Khi client close connection → thread kết thúc
            } catch (IOException e) {
                // Connection closed
            }
        });
        
        // Thread 2: Upstream → Client
        Future<?> upstreamToClient = executor.submit(() -> {
            try {
                dataRelay.relay(
                    upstreamSocket.getInputStream(),
                    clientSocket.getOutputStream()
                );
                // ⭐ Read từ upstream, write vào client
                // ⭐ Khi upstream close connection → thread kết thúc
            } catch (IOException e) {
                // Connection closed
            }
        });
        
        // ⭐ Chờ cả 2 threads kết thúc
        clientToUpstream.get();
        upstreamToClient.get();
        
    } finally {
        executor.shutdownNow();
    }
}
```

```
┌─────────────────────────────────────────────────────────────────────┐
│ DataRelay.relay()                                                   │
└─────────────────────────────────────────────────────────────────────┘
File: DataRelay.java

public void relay(InputStream input, OutputStream output) 
    throws IOException {
    
    byte[] buffer = new byte[8192];  // 8KB buffer
    int bytesRead;
    
    // ⭐ Loop vô hạn, đọc và ghi cho đến khi connection đóng
    while ((bytesRead = input.read(buffer)) != -1) {
        output.write(buffer, 0, bytesRead);
        output.flush();
    }
    
    // Khi input.read() return -1 → connection closed → exit loop
}
```

### 4.3. Diagram: HTTPS Request Flow

```
┌───────────────┐
│     Phone     │
│ 192.168.2.230 │
└───────┬───────┘
        │
        │ CONNECT www.google.com:443 HTTP/1.1
        │ Host: www.google.com:443
        ▼
┌────────────────────────────┐
│   ClientHandler            │
│   Protocol = HTTPS         │
└───────┬────────────────────┘
        │
        │ dispatch(HTTPS)
        ▼
┌───────────────────────────────────────────────────────────────────┐
│                      HttpsHandler                                 │
├───────────────────────────────────────────────────────────────────┤
│                                                                   │
│  STEP 1: Read CONNECT request                                     │
│  ┌────────────────────────┐                                       │
│  │ CONNECT www.google.com │                                       │
│  │   :443 HTTP/1.1        │                                       │
│  └──────────┬─────────────┘                                       │
│             │                                                     │
│  STEP 2: Parse target                                             │
│  ┌──────────▼───────────┐                                         │
│  │ ConnectRequest       │                                         │
│  │ host: www.google.com │                                         │
│  │ port: 443            │                                         │
│  └──────────┬───────────┘                                         │
│             │                                                     │
│  STEP 3: Access Control                                           │
│  ┌──────────▼─────────────────────────┐                           │
│  │ accessControlService.decide()      │                           │
│  │ → Loop qua rules                   │                           │
│  │ → Match rule #11 (NULL→NULL ALLOW) │                           │
│  │ → Decision: ALLOW                  │                           │
│  └──────────┬─────────────────────────┘                           │
│             │                                                     │
│          ALLOW?                                                   │
│             │ YES                                                 │
│  STEP 4: Connect to upstream                                      │
│  ┌──────────▼───────────────┐                                     │
│  │ Socket upstream          │                                     │
│  │ connect(                 │───────┐                             │
│  │   www.google.com:443     │       │                             │
│  │ )                        │       │                             │
│  └──────────┬───────────────┘       │                             │
│             │                       │                             │
│  STEP 5: Send 200 Connection Established                          │
│  ┌──────────▼───────────────┐       │                             │
│  │ HTTP/1.1 200 Connection  │       │                             │
│  │ Established              │       │                             │
│  └──────────┬───────────────┘       │                             │
│             │                       │                             │
│  STEP 6: Log                        │                             │
│  ┌──────────▼─────────────────┐     │                             │
│  │ connectionLogger.log()     │     │                             │
│  │ ExecutionStatus: CONNECTED │     │                             │
│  └──────────┬─────────────────┘     │                             │
│             │                       │                             │
│          ┌──▼────────┐              │                             │
│          │  MySQL    │              │                             │
│          │INSERT INTO│              │                             │
│          │Connection │              │                             │
│          │   Logs    │              │                             │
│          └───────────┘              │                             │
│                                     │                             │
│  STEP 7: Start Relay (TUNNEL)      │                             │
│  ┌─────────────────────────────────┼─────────────┐               │
│  │ tunnelManager.relay()           │             │               │
│  │                                 │             │               │
│  │  ┌───────────────────┐          │             │               │
│  │  │ Thread 1:         │          │             │               │
│  │  │ Client→Upstream   │──────────┼─────────────┤               │
│  │  │ TLS ClientHello   │          │             │               │
│  │  │ Encrypted Data    │          │             │               │
│  │  └───────────────────┘          │             │               │
│  │                                 │             │               │
│  │  ┌───────────────────┐          │             │               │
│  │  │ Thread 2:         │          │             │               │
│  │  │ Upstream→Client   │◄─────────┼─────────────┤               │
│  │  │ TLS ServerHello   │          │             │               │
│  │  │ Encrypted Data    │          │             │               │
│  │  └───────────────────┘          │             │               │
│  │                                 │             │               │
│  │  ⭐ Proxy KHÔNG decrypt data    │             │               │
│  │  ⭐ Chỉ relay bytes giữa 2 bên  │             │               │
│  └─────────────────────────────────┼─────────────┘               │
└─────────────────────────────────────┼─────────────────────────────┘
                                      │
                                      ▼
                            ┌──────────────────────┐
                            │  www.google.com:443  │
                            │   Upstream Server    │
                            └──────────────────────┘
```

---

## 5. Luồng Access Control (Kiểm Tra Rules)

### 5.1. AccessControlService.decide() - Core Logic

```
┌─────────────────────────────────────────────────────────────────────┐
│ AccessControlService.decide()                                       │
└─────────────────────────────────────────────────────────────────────┘
File: AccessControlService.java

public AccessDecision decide(AccessRequest request) {
    
    // request:
    //   clientIp: "192.168.2.230"
    //   destinationHost: "facebook.com"
    //   destinationIp: null
    //   destinationPort: 443
    //   protocol: "HTTPS"
    
    // ═══════════════════════════════════════════════════════════════
    // STEP 1: Loop qua tất cả rules (đã sort theo priority)
    // ═══════════════════════════════════════════════════════════════
    
    for (AccessRule rule : ruleManager.getRules()) {
        
        // Rules được sort theo thứ tự:
        // 1. Priority DESC (9000 trước 100)
        // 2. Specificity DESC (cụ thể hơn trước)
        // 3. BLOCK before ALLOW
        // 4. ID ASC
        
        // Rule #3: ClientIp=NULL, Target=facebook.com, Action=BLOCK, Priority=9000
        // Rule #4: ClientIp=NULL, Target=fb.com, Action=BLOCK, Priority=9000
        // Rule #9: ClientIp=NULL, Target=facebook.com, Action=BLOCK, Priority=9000
        // Rule #11: ClientIp=NULL, Target=NULL, Action=ALLOW, Priority=100
        // Rule #12: ClientIp=NULL, Target=NULL, Action=ALLOW, Priority=100
        
        // ═══════════════════════════════════════════════════════════
        // STEP 2: Check từng rule
        // ═══════════════════════════════════════════════════════════
        
        if (matches(rule, request)) {
            
            // ⭐ Rule đầu tiên match → return ngay (first-match wins)
            
            return new AccessDecision(
                rule.action(),      // BLOCK hoặc ALLOW
                RULE_MATCH,         // "RULE_MATCH"
                rule                // Rule object (có id, priority, v.v.)
            );
        }
    }
    
    // ═══════════════════════════════════════════════════════════════
    // STEP 3: Không có rule nào match → Default DENY
    // ═══════════════════════════════════════════════════════════════
    
    return new AccessDecision(
        AccessRule.Action.BLOCK,
        DEFAULT_DENY,              // "DEFAULT_DENY"
        null                       // No matched rule
    );
}

// ═══════════════════════════════════════════════════════════════════
// matches() - Check xem rule có match request không
// ═══════════════════════════════════════════════════════════════════

private static boolean matches(AccessRule rule, AccessRequest request) {
    
    // Rule match request khi TẤT CẢ điều kiện đều đúng:
    
    return matchesOptional(rule.clientIp(), request.clientIp())
        && matchesTarget(rule.target(), request.destinationHost(), 
                         request.destinationIp())
        && (rule.targetPort() == null 
            || rule.targetPort().equals(request.destinationPort()))
        && (rule.protocol() == null 
            || rule.protocol().equals(request.protocol()));
}

// ═══════════════════════════════════════════════════════════════════
// matchesOptional() - Check field optional (NULL = match any)
// ═══════════════════════════════════════════════════════════════════

private static boolean matchesOptional(String expected, String actual) {
    
    // expected = rule value (from database)
    // actual = request value (from client)
    
    // ⭐ NULL trong database = match tất cả
    // ⭐ Không NULL = phải equal chính xác
    
    return expected == null || expected.equals(actual);
    
    // Ví dụ:
    // expected=NULL, actual="192.168.2.230" → return true (match)
    // expected="192.168.2.230", actual="192.168.2.230" → return true (match)
    // expected="192.168.2.100", actual="192.168.2.230" → return false (không match)
}

// ═══════════════════════════════════════════════════════════════════
// matchesTarget() - Check target (host hoặc IP)
// ═══════════════════════════════════════════════════════════════════

private static boolean matchesTarget(String target, String host, 
                                     String destinationIp) {
    
    // target = rule target (from database)
    // host = request destinationHost
    // destinationIp = request destinationIp (nếu là IP literal)
    
    // ⭐ NULL = match tất cả
    // ⭐ Không NULL = match host HOẶC IP
    
    return target == null 
        || target.equals(host) 
        || target.equals(destinationIp);
    
    // Ví dụ:
    // target=NULL → return true (match any)
    // target="facebook.com", host="facebook.com" → return true
    // target="facebook.com", host="google.com" → return false
    // target="1.2.3.4", destinationIp="1.2.3.4" → return true
}
```

### 5.2. Example: Facebook Request

```
┌─────────────────────────────────────────────────────────────────────┐
│ Example: Client truy cập facebook.com                               │
└─────────────────────────────────────────────────────────────────────┘

Request:
  clientIp: "192.168.2.230"
  destinationHost: "facebook.com"
  destinationIp: null
  destinationPort: 443
  protocol: "HTTPS"

Rules trong memory (đã sort):
  Rule #3:  ClientIp=NULL, Target=facebook.com, Port=NULL, Protocol=NULL, Action=BLOCK, Priority=9000
  Rule #4:  ClientIp=NULL, Target=fb.com, Port=NULL, Protocol=NULL, Action=BLOCK, Priority=9000
  Rule #9:  ClientIp=NULL, Target=facebook.com, Port=NULL, Protocol=NULL, Action=BLOCK, Priority=9000
  Rule #11: ClientIp=NULL, Target=NULL, Port=NULL, Protocol=NULL, Action=ALLOW, Priority=100
  Rule #12: ClientIp=NULL, Target=NULL, Port=NULL, Protocol=NULL, Action=ALLOW, Priority=100

Loop:

  ┌─────────────────────────────────────────────────────────────────┐
  │ Check Rule #3                                                   │
  └─────────────────────────────────────────────────────────────────┘
  
  matchesOptional(rule.clientIp, request.clientIp)
    → matchesOptional(NULL, "192.168.2.230")
    → NULL == null → return true ✓
  
  matchesTarget(rule.target, request.destinationHost, request.destinationIp)
    → matchesTarget("facebook.com", "facebook.com", null)
    → "facebook.com".equals("facebook.com") → return true ✓
  
  rule.targetPort() == null
    → NULL == null → return true ✓
  
  rule.protocol() == null
    → NULL == null → return true ✓
  
  → matches() = true ✓✓✓
  
  → ⭐ MATCH! Return AccessDecision:
       action: BLOCK
       reason: "RULE_MATCH"
       matchedRule: Rule #3
  
  → Loop kết thúc (first-match wins)

Result:
  Decision: BLOCK
  MatchedRule: #3
  → Client bị chặn, không tạo connection tới facebook.com
  → Response: 403 Forbidden
  → Log: Action=BLOCK, MatchedRuleId=3, ExecutionStatus=BLOCKED
```

### 5.3. Example: Google Request

```
┌─────────────────────────────────────────────────────────────────────┐
│ Example: Client truy cập google.com                                 │
└─────────────────────────────────────────────────────────────────────┘

Request:
  clientIp: "192.168.2.230"
  destinationHost: "google.com"
  destinationIp: null
  destinationPort: 443
  protocol: "HTTPS"

Rules trong memory (đã sort):
  Rule #3:  ClientIp=NULL, Target=facebook.com, Port=NULL, Protocol=NULL, Action=BLOCK, Priority=9000
  Rule #4:  ClientIp=NULL, Target=fb.com, Port=NULL, Protocol=NULL, Action=BLOCK, Priority=9000
  Rule #9:  ClientIp=NULL, Target=facebook.com, Port=NULL, Protocol=NULL, Action=BLOCK, Priority=9000
  Rule #11: ClientIp=NULL, Target=NULL, Port=NULL, Protocol=NULL, Action=ALLOW, Priority=100
  Rule #12: ClientIp=NULL, Target=NULL, Port=NULL, Protocol=NULL, Action=ALLOW, Priority=100

Loop:

  ┌─────────────────────────────────────────────────────────────────┐
  │ Check Rule #3                                                   │
  └─────────────────────────────────────────────────────────────────┘
  
  matchesTarget("facebook.com", "google.com", null)
    → "facebook.com".equals("google.com") → false ✗
  
  → matches() = false ✗
  → Continue to next rule
  
  ┌─────────────────────────────────────────────────────────────────┐
  │ Check Rule #4                                                   │
  └─────────────────────────────────────────────────────────────────┘
  
  matchesTarget("fb.com", "google.com", null)
    → "fb.com".equals("google.com") → false ✗
  
  → matches() = false ✗
  → Continue to next rule
  
  ┌─────────────────────────────────────────────────────────────────┐
  │ Check Rule #9                                                   │
  └─────────────────────────────────────────────────────────────────┘
  
  matchesTarget("facebook.com", "google.com", null)
    → "facebook.com".equals("google.com") → false ✗
  
  → matches() = false ✗
  → Continue to next rule
  
  ┌─────────────────────────────────────────────────────────────────┐
  │ Check Rule #11                                                  │
  └─────────────────────────────────────────────────────────────────┘
  
  matchesOptional(NULL, "192.168.2.230") → true ✓
  matchesTarget(NULL, "google.com", null) → true ✓ (NULL match any)
  rule.targetPort() == null → true ✓
  rule.protocol() == null → true ✓
  
  → matches() = true ✓✓✓
  
  → ⭐ MATCH! Return AccessDecision:
       action: ALLOW
       reason: "RULE_MATCH"
       matchedRule: Rule #11
  
  → Loop kết thúc

Result:
  Decision: ALLOW
  MatchedRule: #11
  → Client được phép kết nối tới google.com
  → Tạo connection, relay data
  → Log: Action=ALLOW, MatchedRuleId=11, ExecutionStatus=CONNECTED
```

### 5.4. Diagram: Access Control Flow

```
┌───────────────────────────────────┐
│   AccessControlService.decide()   │
└──────────────┬────────────────────┘
               │
               │ AccessRequest:
               │ - clientIp
               │ - destinationHost
               │ - destinationPort
               │ - protocol
               ▼
        ┌──────────────┐
        │  RuleManager │
        │  .getRules() │
        └──────┬───────┘
               │
               │ Sorted Rules (Priority DESC)
               ▼
        ┌──────────────────┐
        │  Loop qua rules  │
        └──────┬───────────┘
               │
        ┌──────▼───────────────────────────┐
        │   For each rule:                 │
        │   matches(rule, request)?        │
        └──────┬───────────────┬───────────┘
               │               │
            YES│               │NO
               │               │
               ▼               └──► Continue to next rule
       ┌────────────┐
       │   MATCH!   │
       │   Return:  │
       │   - action │
       │   - reason │
       │   - rule   │
       └────────────┘
               
               If no match → Return DEFAULT_DENY

matches(rule, request):
  ┌─────────────────────────────────────┐
  │ 1. matchesOptional(clientIp)        │
  │    NULL or equals?                  │
  ├─────────────────────────────────────┤
  │ 2. matchesTarget(target)            │
  │    NULL or equals host/IP?          │
  ├─────────────────────────────────────┤
  │ 3. targetPort                       │
  │    NULL or equals?                  │
  ├─────────────────────────────────────┤
  │ 4. protocol                         │
  │    NULL or equals?                  │
  └─────────────────────────────────────┘
  
  ALL must be true → match = true
```

---

## 6. Luồng Ghi Log

### 6.1. ConnectionLogger.log() - Insert Log

```
┌─────────────────────────────────────────────────────────────────────┐
│ ConnectionLogger.log()                                              │
└─────────────────────────────────────────────────────────────────────┘
File: ConnectionLogger.java

public boolean log(
    AccessControlService.AccessRequest request,
    AccessControlService.AccessDecision decision,
    ConnectionLog.ExecutionStatus executionStatus,
    String errorMessage
) {
    
    // request:
    //   clientIp: "192.168.2.230"
    //   destinationHost: "facebook.com"
    //   destinationPort: 443
    //   protocol: "HTTPS"
    
    // decision:
    //   action: BLOCK
    //   reason: "RULE_MATCH"
    //   matchedRule: Rule #3
    
    // executionStatus: BLOCKED (hoặc CONNECTED, ERROR)
    // errorMessage: null (hoặc error details)
    
    // ═══════════════════════════════════════════════════════════════
    // STEP 1: Extract matched rule ID
    // ═══════════════════════════════════════════════════════════════
    
    Long matchedRuleId = decision.matchedRule() == null
        ? null
        : decision.matchedRule().id();
    
    // matchedRuleId = 3 (từ Rule #3)
    
    // ═══════════════════════════════════════════════════════════════
    // STEP 2: Normalize target
    // ═══════════════════════════════════════════════════════════════
    
    String target = normalizeTarget(
        request.destinationHost(),
        request.destinationIp()
    );
    
    // target = "facebook.com" (lowercase)
    
    // ═══════════════════════════════════════════════════════════════
    // STEP 3: Create ConnectionLog object
    // ═══════════════════════════════════════════════════════════════
    
    try {
        ConnectionLog log = new ConnectionLog(
            LocalDateTime.now(ZoneOffset.UTC),  // Timestamp (UTC)
            request.clientIp(),                  // "192.168.2.230"
            target,                              // "facebook.com"
            request.destinationPort(),           // 443
            request.protocol(),                  // "HTTPS"
            decision.action(),                   // BLOCK
            matchedRuleId,                       // 3
            decision.reason(),                   // "RULE_MATCH"
            executionStatus,                     // BLOCKED
            errorMessage                         // null
        );
        
        // log object:
        //   timestamp: 2024-12-06 10:30:45
        //   clientIp: "192.168.2.230"
        //   target: "facebook.com"
        //   targetPort: 443
        //   protocol: "HTTPS"
        //   action: BLOCK
        //   matchedRuleId: 3
        //   reason: "RULE_MATCH"
        //   executionStatus: BLOCKED
        //   errorMessage: null
        
        // ═══════════════════════════════════════════════════════════
        // STEP 4: Insert into database
        // ═══════════════════════════════════════════════════════════
        
        logWriter.insert(log);
        
        // → LogRepository.insert(log)
        // → SQL: INSERT INTO ConnectionLogs
        //        (Timestamp, ClientIp, Target, TargetPort, Protocol,
        //         Action, MatchedRuleId, Reason, ExecutionStatus, ErrorMessage)
        //        VALUES
        //        ('2024-12-06 10:30:45', '192.168.2.230', 'facebook.com', 
        //         443, 'HTTPS', 'BLOCK', 3, 'RULE_MATCH', 'BLOCKED', NULL)
        
        return true;  // Success
        
    } catch (SQLException exception) {
        
        System.err.println("ConnectionLogger: failed to persist connection log"
            + " (SQLState=" + safeSqlState(exception.getSQLState()) + ")");
        
        return false;  // Fail (nhưng không throw exception)
        
    } catch (RuntimeException exception) {
        
        System.err.println("ConnectionLogger: failed to create connection log"
            + " (" + exception.getClass().getSimpleName() + ")");
        
        return false;  // Fail
    }
}
```

### 6.2. LogRepository.insert() - Database Insert

```
┌─────────────────────────────────────────────────────────────────────┐
│ LogRepository.insert()                                              │
└─────────────────────────────────────────────────────────────────────┘
File: LogRepository.java

@Override
public void insert(ConnectionLog log) throws SQLException {
    
    String sql = """
        INSERT INTO ConnectionLogs
        (Timestamp, ClientIp, Target, TargetPort, Protocol,
         Action, MatchedRuleId, Reason, ExecutionStatus, ErrorMessage)
        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
        """;
    
    try (Connection conn = dataSource.getConnection();
         PreparedStatement stmt = conn.prepareStatement(sql)) {
        
        // ⭐ Set parameters (prevent SQL injection)
        stmt.setObject(1, log.timestamp());          // 2024-12-06 10:30:45
        stmt.setString(2, log.clientIp());           // "192.168.2.230"
        stmt.setString(3, log.target());             // "facebook.com"
        stmt.setInt(4, log.targetPort());            // 443
        stmt.setString(5, log.protocol());           // "HTTPS"
        stmt.setString(6, log.action().name());      // "BLOCK"
        
        if (log.matchedRuleId() == null) {
            stmt.setNull(7, Types.BIGINT);
        } else {
            stmt.setLong(7, log.matchedRuleId());    // 3
        }
        
        stmt.setString(8, log.reason());             // "RULE_MATCH"
        stmt.setString(9, log.executionStatus().name()); // "BLOCKED"
        stmt.setString(10, log.errorMessage());      // NULL
        
        // ⭐ Execute INSERT
        stmt.executeUpdate();
        
        // → MySQL executes:
        //   INSERT INTO ConnectionLogs (...) VALUES (...)
        
        // → New row in ConnectionLogs table
    }
}
```

### 6.3. Database: ConnectionLogs Table

```sql
-- Table structure
CREATE TABLE ConnectionLogs (
    LogId BIGINT PRIMARY KEY AUTO_INCREMENT,
    Timestamp DATETIME NOT NULL,
    ClientIp VARCHAR(45) NOT NULL,
    Target VARCHAR(253) NOT NULL,
    TargetPort INT NOT NULL,
    Protocol VARCHAR(10) NOT NULL,
    Action VARCHAR(10) NOT NULL,
    MatchedRuleId BIGINT NULL,
    Reason VARCHAR(50) NOT NULL,
    ExecutionStatus VARCHAR(20) NOT NULL,
    ErrorMessage TEXT NULL
);

-- Example row after insert
LogId | Timestamp           | ClientIp       | Target       | TargetPort | Protocol | Action | MatchedRuleId | Reason     | ExecutionStatus | ErrorMessage
------|---------------------|----------------|--------------|------------|----------|--------|---------------|------------|-----------------|-------------
1     | 2024-12-06 10:30:45 | 192.168.2.230  | facebook.com | 443        | HTTPS    | BLOCK  | 3             | RULE_MATCH | BLOCKED         | NULL
2     | 2024-12-06 10:31:12 | 192.168.2.230  | google.com   | 443        | HTTPS    | ALLOW  | 11            | RULE_MATCH | CONNECTED       | NULL
3     | 2024-12-06 10:31:45 | 192.168.2.230  | youtube.com  | 443        | HTTPS    | BLOCK  | 15            | RULE_MATCH | BLOCKED         | NULL
```

### 6.4. Diagram: Logging Flow

```
┌──────────────────────────┐
│  HttpHandler/HttpsHandler│
│  (after access check)    │
└───────────┬──────────────┘
            │
            │ accessRequest, decision, status
            ▼
┌────────────────────────────────┐
│   ConnectionLogger.log()       │
├────────────────────────────────┤
│ 1. Extract matched rule ID     │
│ 2. Normalize target            │
│ 3. Create ConnectionLog object │
│ 4. Call logWriter.insert()     │
└───────────┬────────────────────┘
            │
            │ ConnectionLog object
            ▼
┌────────────────────────────────┐
│   LogRepository.insert()       │
├────────────────────────────────┤
│ 1. Build SQL INSERT            │
│ 2. Set PreparedStatement       │
│ 3. executeUpdate()             │
└───────────┬────────────────────┘
            │
            │ SQL INSERT
            ▼
     ┌──────────────┐
     │    MySQL     │
     │ ConnectionLogs│
     │   (table)    │
     └──────────────┘
            │
            │ New row inserted
            ▼
     ┌──────────────┐
     │  Dashboard   │
     │  reads logs  │
     │  for display │
     └──────────────┘
```

---

## 7. Luồng Admin Dashboard

### 7.1. Admin Login Flow

```
┌─────────────────────────────────────────────────────────────────────┐
│ Browser: http://localhost:8081                                      │
└─────────────────────────────────────────────────────────────────────┘

GET /
  → Redirect to /login

GET /login
  → Return login.html

POST /api/auth/login
Body: {
  "username": "admin",
  "password": "admin123"
}
  
  → AuthController.login(LoginRequest)
  → AuthService.authenticate(username, password)
  
  → AdminUserRepository.findByUsername("admin")
  → SQL: SELECT * FROM AdminUsers WHERE Username = 'admin'
  → Result: AdminUser {id: 1, username: "admin", passwordHash: "$2a$..."}
  
  → PasswordEncoder.matches("admin123", passwordHash)
  → BCrypt verify → true ✓
  
  → HttpSession.setAttribute("adminId", 1)
  → HttpSession.setAttribute("username", "admin")
  
  → AuditService.record("LOGIN", ...)
  → SQL: INSERT INTO AuditLogs (...)
  
  → Response: AdminResponse {username: "admin", displayName: "Administrator"}

GET /dashboard
  → AuthInterceptor checks session
  → Session has "adminId" → allow
  → Return dashboard.html
```

### 7.2. View Logs Flow

```
┌─────────────────────────────────────────────────────────────────────┐
│ Browser: Dashboard → Logs Tab                                       │
└─────────────────────────────────────────────────────────────────────┘

GET /api/logs?page=0&size=20&sort=desc
  
  → LogController.list(page, size, sort, filters)
  → LogService.list(page, size, sort, filters)
  
  → LogRepository.findPage(page, size, sort, filters)
  → SQL: SELECT * FROM ConnectionLogs
         ORDER BY Timestamp DESC
         LIMIT 20 OFFSET 0
  
  → Result: List<ConnectionLog> (20 logs)
  
  → Map to List<LogResponse>
  
  → Response: PageResponse<LogResponse> {
      content: [
        {
          logId: 3,
          timestamp: "2024-12-06T10:31:45Z",
          clientIp: "192.168.2.230",
          target: "youtube.com",
          targetPort: 443,
          protocol: "HTTPS",
          action: "BLOCK",
          matchedRuleId: 15,
          reason: "RULE_MATCH",
          executionStatus: "BLOCKED"
        },
        ...
      ],
      page: 0,
      size: 20,
      totalElements: 125,
      totalPages: 7
    }
  
  → JavaScript renders table with 20 rows
  → User clicks "Next Page" → GET /api/logs?page=1&size=20
```

### 7.3. Create Rule Flow

```
┌─────────────────────────────────────────────────────────────────────┐
│ Browser: Dashboard → Rules → Create New Rule                        │
└─────────────────────────────────────────────────────────────────────┘

POST /api/rules
Body: {
  "clientIp": null,
  "target": "tiktok.com",
  "targetPort": null,
  "protocol": null,
  "action": "BLOCK",
  "priority": 8000,
  "enabled": true
}
  
  → RuleController.create(RuleRequest, AdminPrincipal)
  → RuleService.create(request, principal)
  
  ┌────────────────────────────────────────────────────┐
  │ STEP 1: Validate & Normalize                       │
  └────────────────────────────────────────────────────┘
  
  → normalize(request)
     - clientIp: null (NULL = match any)
     - target: "tiktok.com" (lowercase)
     - targetPort: null
     - protocol: null
     - action: BLOCK
     - priority: 8000
     - enabled: true
  
  ┌────────────────────────────────────────────────────┐
  │ STEP 2: Insert into database                       │
  └────────────────────────────────────────────────────┘
  
  → RuleRepository.insert(rule)
  → SQL: INSERT INTO AccessRules
         (ClientIp, Target, TargetPort, Protocol, Action, Priority, IsEnabled)
         VALUES (NULL, 'tiktok.com', NULL, NULL, 'BLOCK', 8000, 1)
  → Return generated RuleId: 16
  
  ┌────────────────────────────────────────────────────┐
  │ STEP 3: Audit log                                  │
  └────────────────────────────────────────────────────┘
  
  → AuditService.record(principal, "CREATE", "ACCESS_RULE", 16, "Rule #16 | ...")
  → SQL: INSERT INTO AuditLogs (...)
  
  ┌────────────────────────────────────────────────────┐
  │ STEP 4: ⭐ Reload Proxy Server rules               │
  └────────────────────────────────────────────────────┘
  
  → ProxyControlClient.reloadRules()
  → HTTP POST http://127.0.0.1:8082/admin/reload-rules
     Header: X-Admin-Token: dev-token-change-me
  
  → ProxyControlServer.handleReload()
  → RuleManager.reload()
  → SQL: SELECT * FROM AccessRules WHERE IsEnabled = 1
  → Sort rules
  → rules = newRules (⭐ UPDATE MEMORY)
  → Response: {"status":"ok","rules":6}
  
  → ProxyControlClient return: null (success)
  
  ┌────────────────────────────────────────────────────┐
  │ STEP 5: Response to browser                        │
  └────────────────────────────────────────────────────┘
  
  → Response: RuleMutationResponse {
      rule: {
        id: 16,
        clientIp: null,
        target: "tiktok.com",
        targetPort: null,
        protocol: null,
        action: "BLOCK",
        priority: 8000,
        enabled: true
      },
      warning: null  // ⭐ NULL = reload thành công
    }
  
  → JavaScript displays: "Rule đã được tạo và áp dụng" (màu xanh)
  → Table refreshes with new rule
```

### 7.4. Diagram: Dashboard Interaction

```
┌────────────────┐
│    Browser     │
│   localhost    │
│     :8081      │
└────────┬───────┘
         │
         │ POST /api/rules (Create new rule)
         ▼
┌──────────────────────────────────────┐
│          Admin API                   │
│          (port 8081)                 │
├──────────────────────────────────────┤
│                                      │
│  RuleController                      │
│       ↓                              │
│  RuleService.create()                │
│       ↓                              │
│  ┌────────────────────┐              │
│  │ 1. Validate        │              │
│  │ 2. INSERT → MySQL  │──────┐       │
│  │ 3. Audit log       │      │       │
│  │ 4. Reload proxy    │      │       │
│  └─────────┬──────────┘      │       │
│            │                 │       │
│            │                 │       │
│  ProxyControlClient          │       │
│       ↓                      │       │
│  POST /admin/reload-rules    │       │
└──────┼───────────────────────┼───────┘
       │                       │
       │                       ▼
       │                ┌──────────────┐
       │                │    MySQL     │
       │                │ AccessRules  │
       │                │ AuditLogs    │
       │                └──────────────┘
       │
       │ HTTP POST
       ▼
┌──────────────────────────────────────┐
│       Proxy Server (8080, 8082)      │
├──────────────────────────────────────┤
│                                      │
│  ProxyControlServer (8082)           │
│       ↓                              │
│  handleReload()                      │
│       ↓                              │
│  RuleManager.reload()                │
│       ↓                              │
│  ┌────────────────────┐              │
│  │ 1. Query MySQL     │◄─────────────┤
│  │ 2. Sort rules      │              │
│  │ 3. rules = new     │              │
│  └────────────────────┘              │
│       ↓                              │
│  Response: OK                        │
└──────┬───────────────────────────────┘
       │
       │ {"status":"ok","rules":6}
       ▼
┌──────────────────────────────────────┐
│          Admin API                   │
│  ProxyControlClient                  │
│       ↓                              │
│  return null (success)               │
│       ↓                              │
│  RuleMutationResponse                │
└──────┬───────────────────────────────┘
       │
       │ {"rule":{...},"warning":null}
       ▼
┌────────────────┐
│    Browser     │
│  Display:      │
│  "Thành công"  │
└────────────────┘
```

---

## 8. Luồng Auto-Reload Rules

**Chi tiết đã được giải thích trong tài liệu trước (Proxy Control API), tóm tắt:**

```
Admin thay đổi rule trên dashboard
  → Admin API lưu vào MySQL
  → Admin API gọi POST http://127.0.0.1:8082/admin/reload-rules
  → Proxy Control API nhận request
  → Verify token
  → Gọi RuleManager.reload()
  → Load rules mới từ MySQL
  → Update rules trong memory (volatile List)
  → Response OK
  → Client kết nối mới sử dụng rules mới ngay lập tức
```

---

## 9. Sơ Đồ Tổng Quan

### 9.1. System Architecture

```
┌─────────────────────────────────────────────────────────────────────┐
│                        CLIENT LAYER                                 │
├─────────────────────────────────────────────────────────────────────┤
│                                                                     │
│  ┌──────────────┐     ┌──────────────┐     ┌──────────────┐       │
│  │    Phone     │     │   Laptop     │     │    Admin     │       │
│  │  (Proxy)     │     │  (Proxy)     │     │  (Browser)   │       │
│  └──────┬───────┘     └──────┬───────┘     └──────┬───────┘       │
│         │                    │                    │               │
└─────────┼────────────────────┼────────────────────┼───────────────┘
          │                    │                    │
          │ HTTP/HTTPS         │ HTTP/HTTPS         │ HTTP (Admin UI)
          │ Port 8080          │ Port 8080          │ Port 8081
          │                    │                    │
┌─────────▼────────────────────▼────────────────────▼───────────────┐
│                      APPLICATION LAYER                            │
├───────────────────────────────────────────────────────────────────┤
│                                                                   │
│  ┌────────────────────────────────┐  ┌──────────────────────┐    │
│  │      Proxy Server (8080)       │  │  Admin API (8081)    │    │
│  ├────────────────────────────────┤  ├──────────────────────┤    │
│  │  ProxyServer                   │  │  Spring Boot App     │    │
│  │   ↓                            │  │   ↓                  │    │
│  │  ConnectionManager             │  │  Controllers         │    │
│  │   ↓                            │  │   ↓                  │    │
│  │  ClientHandler (Thread Pool)   │  │  Services            │    │
│  │   ↓                            │  │   ↓                  │    │
│  │  HttpHandler / HttpsHandler    │  │  Repositories        │    │
│  │   ↓                            │  │                      │    │
│  │  AccessControlService          │  │  ┌───────────────┐   │    │
│  │   ↓                            │  │  │ProxyControl   │   │    │
│  │  RuleManager (rules in memory) │◄─┼──┤   Client      │   │    │
│  │   ↓                            │  │  └───────────────┘   │    │
│  │  ConnectionLogger              │  │                      │    │
│  │                                │  │                      │    │
│  │  ┌─────────────────────────┐   │  │                      │    │
│  │  │ProxyControlServer (8082)│   │  │                      │    │
│  │  │  - /admin/health        │   │  │                      │    │
│  │  │  - /admin/stats         │   │  │                      │    │
│  │  │  - /admin/reload-rules  │◄──┼──┼──────────────────────┤    │
│  │  └─────────────────────────┘   │  │                      │    │
│  └────────────────────────────────┘  └──────────────────────┘    │
│                                                                   │
└───────────────────────────┬───────────────────────────────────────┘
                            │
                            │ JDBC
                            │
┌───────────────────────────▼───────────────────────────────────────┐
│                       DATABASE LAYER                              │
├───────────────────────────────────────────────────────────────────┤
│                                                                   │
│  ┌─────────────────────────────────────────────────────────┐     │
│  │                  MySQL (Docker)                         │     │
│  ├─────────────────────────────────────────────────────────┤     │
│  │  - AccessRules       (Proxy rules)                      │     │
│  │  - ConnectionLogs    (Traffic logs)                     │     │
│  │  - AdminUsers        (Admin accounts)                   │     │
│  │  - AuditLogs         (Admin activity logs)              │     │
│  └─────────────────────────────────────────────────────────┘     │
│                                                                   │
└───────────────────────────────────────────────────────────────────┘
```

### 9.2. Request Flow Summary

```
┌─────────────────┐
│  Client Request │
└────────┬────────┘
         │
         ▼
┌────────────────────┐
│  ProxyServer       │
│  serverSocket      │
│  .accept()         │
└────────┬───────────┘
         │
         ▼
┌────────────────────┐
│ ConnectionManager  │
│ .handleClient()    │
└────────┬───────────┘
         │
         ▼
┌────────────────────┐
│  ClientHandler     │
│  .run()            │
└────────┬───────────┘
         │
         │ Read request line
         │ Determine protocol
         ▼
    ┌────────┐
    │Protocol│
    └────┬───┘
         │
    ┌────┴─────┐
    │          │
    ▼          ▼
┌──────┐  ┌────────┐
│ HTTP │  │ HTTPS  │
│Handler│  │Handler │
└──┬───┘  └───┬────┘
   │          │
   │ Access   │ Access
   │ Control  │ Control
   ▼          ▼
┌──────────────────────┐
│AccessControlService  │
│  .decide()           │
└──────┬───────────────┘
       │
   ┌───┴────┐
   │        │
  BLOCK   ALLOW
   │        │
   │        ▼
   │   ┌─────────────┐
   │   │ Connect to  │
   │   │ Upstream    │
   │   └──────┬──────┘
   │          │
   │          ▼
   │   ┌─────────────┐
   │   │ Relay Data  │
   │   └──────┬──────┘
   │          │
   └──────────┤
              │
              ▼
       ┌────────────┐
       │   Logger   │
       │  .log()    │
       └──────┬─────┘
              │
              ▼
         ┌─────────┐
         │  MySQL  │
         │   Log   │
         └─────────┘
```

---

## 10. Data Flow Diagram

### 10.1. Complete Data Flow

```
START: Client opens browser, navigates to facebook.com

1. CLIENT → PROXY
   ┌──────────────────────────────────────────────────────┐
   │ Phone (192.168.2.230)                                │
   │ → TCP SYN to 192.168.2.5:8080                        │
   └──────────────────────────────────────────────────────┘

2. PROXY: Accept Connection
   ┌──────────────────────────────────────────────────────┐
   │ ProxyServer.serverSocket.accept()                    │
   │ → Returns clientSocket (192.168.2.230:54321)         │
   │ → ConnectionManager.handleClient(clientSocket)       │
   │ → Submit ClientHandler to thread pool                │
   └──────────────────────────────────────────────────────┘

3. PROXY: Read Request
   ┌──────────────────────────────────────────────────────┐
   │ ClientHandler.run()                                  │
   │ → Read request line: "CONNECT facebook.com:443 ..."  │
   │ → Determine protocol: HTTPS                          │
   │ → Dispatch to HttpsHandler                           │
   └──────────────────────────────────────────────────────┘

4. PROXY: Parse Request
   ┌──────────────────────────────────────────────────────┐
   │ HttpsHandler.handle()                                │
   │ → Parse: host=facebook.com, port=443                 │
   └──────────────────────────────────────────────────────┘

5. PROXY → RULEMANAGER: Get Rules
   ┌──────────────────────────────────────────────────────┐
   │ accessControlService.decide()                        │
   │ → ruleManager.getRules()                             │
   │ → Returns: [Rule#3, Rule#4, ..., Rule#11, Rule#12]  │
   └──────────────────────────────────────────────────────┘

6. PROXY: Check Rules
   ┌──────────────────────────────────────────────────────┐
   │ Loop qua rules:                                      │
   │ → Rule #3: ClientIp=NULL, Target=facebook.com        │
   │            → MATCH!                                  │
   │            → Action: BLOCK                           │
   │            → Break loop                              │
   └──────────────────────────────────────────────────────┘

7. PROXY → DATABASE: Log BLOCKED
   ┌──────────────────────────────────────────────────────┐
   │ connectionLogger.log()                               │
   │ → LogRepository.insert()                             │
   │ → SQL: INSERT INTO ConnectionLogs                    │
   │        (Timestamp, ClientIp, Target, Action, ...)    │
   │        VALUES ('2024-12-06 10:30:45',                │
   │                '192.168.2.230',                      │
   │                'facebook.com',                       │
   │                'BLOCK', ...)                         │
   └──────────────────────────────────────────────────────┘

8. PROXY → CLIENT: 403 Forbidden
   ┌──────────────────────────────────────────────────────┐
   │ HttpsHandler.sendError(403, "Forbidden")             │
   │ → Write to clientSocket:                             │
   │   "HTTP/1.1 403 Forbidden\r\n"                       │
   │   "Content-Length: 9\r\n"                            │
   │   "\r\n"                                             │
   │   "Forbidden"                                        │
   │ → Close clientSocket                                 │
   └──────────────────────────────────────────────────────┘

9. CLIENT: Display Error
   ┌──────────────────────────────────────────────────────┐
   │ Phone browser receives 403                           │
   │ → Display: "Cannot connect to facebook.com"          │
   └──────────────────────────────────────────────────────┘

END

═══════════════════════════════════════════════════════════

START: Client navigates to google.com

1-4. (Same as above, but target=google.com)

5-6. PROXY: Check Rules
   ┌──────────────────────────────────────────────────────┐
   │ Loop qua rules:                                      │
   │ → Rule #3: Target=facebook.com ≠ google.com → Skip   │
   │ → Rule #4: Target=fb.com ≠ google.com → Skip         │
   │ → Rule #9: Target=facebook.com ≠ google.com → Skip   │
   │ → Rule #11: ClientIp=NULL, Target=NULL               │
   │             → MATCH! (NULL matches any)              │
   │             → Action: ALLOW                          │
   │             → Break loop                             │
   └──────────────────────────────────────────────────────┘

7. PROXY → GOOGLE: Connect
   ┌──────────────────────────────────────────────────────┐
   │ tunnelManager.connect(host, port)                    │
   │ → new Socket()                                       │
   │ → socket.connect(google.com:443, timeout=10s)        │
   │ → Connection established                             │
   └──────────────────────────────────────────────────────┘

8. PROXY → CLIENT: 200 Connection Established
   ┌──────────────────────────────────────────────────────┐
   │ HttpsHandler.writeEstablished()                      │
   │ → Write to clientSocket:                             │
   │   "HTTP/1.1 200 Connection Established\r\n\r\n"      │
   └──────────────────────────────────────────────────────┘

9. PROXY → DATABASE: Log CONNECTED
   ┌──────────────────────────────────────────────────────┐
   │ connectionLogger.log()                               │
   │ → SQL: INSERT INTO ConnectionLogs                    │
   │        (Action='ALLOW', ExecutionStatus='CONNECTED') │
   └──────────────────────────────────────────────────────┘

10. PROXY: Start Relay (Tunnel)
   ┌──────────────────────────────────────────────────────┐
   │ tunnelManager.relay(clientSocket, upstreamSocket)    │
   │                                                      │
   │ Thread 1: Client → Google                            │
   │   while (true) {                                     │
   │     data = read(clientSocket)                        │
   │     write(upstreamSocket, data)  // TLS encrypted    │
   │   }                                                  │
   │                                                      │
   │ Thread 2: Google → Client                            │
   │   while (true) {                                     │
   │     data = read(upstreamSocket)                      │
   │     write(clientSocket, data)    // TLS encrypted    │
   │   }                                                  │
   └──────────────────────────────────────────────────────┘

11. CLIENT ↔ GOOGLE: TLS Handshake & Data Transfer
   ┌──────────────────────────────────────────────────────┐
   │ Client → Proxy → Google: TLS ClientHello             │
   │ Google → Proxy → Client: TLS ServerHello             │
   │ ... TLS handshake completes ...                      │
   │ Client → Proxy → Google: Encrypted HTTP GET /        │
   │ Google → Proxy → Client: Encrypted HTTP 200 OK       │
   │ ... data transfer ...                                │
   │ Client closes → Proxy closes → Google closes         │
   └──────────────────────────────────────────────────────┘

END
```

---

## 🎓 Key Takeaways

1. **Proxy Server** chạy trên port 8080, chấp nhận client connections
2. **ConnectionManager** dùng thread pool (50 threads) để xử lý concurrent clients
3. **ClientHandler** đọc request line để xác định HTTP hay HTTPS
4. **HttpHandler** forward HTTP requests, **HttpsHandler** tạo HTTPS tunnels
5. **AccessControlService** check rules theo thứ tự priority, first-match wins
6. **RuleManager** lưu rules trong memory (volatile List), reload từ MySQL
7. **ConnectionLogger** ghi mọi request vào MySQL (BLOCKED hoặc CONNECTED)
8. **Admin Dashboard** quản lý rules, logs qua REST API (port 8081)
9. **ProxyControlServer** (port 8082) nhận lệnh reload từ Admin API
10. **Rules reload tự động** khi admin thay đổi rules trên dashboard

---

## 📌 Lưu ý quan trọng

- **NULL trong database = match any** (ClientIp=NULL match tất cả IPs)
- **String `"*"` KHÔNG phải wildcard** - code không hỗ trợ wildcard string matching
- **Rules sort theo Priority DESC** - priority cao được check trước
- **First-match wins** - rule đầu tiên match sẽ được áp dụng
- **Default policy: BLOCK** - nếu không có rule nào match
- **HTTPS tunnel: proxy không decrypt** - chỉ relay encrypted bytes
- **Logs ghi mọi request** - kể cả BLOCKED và CONNECTED
- **Thread-safe với volatile** - rules update không cần restart

Tài liệu này cung cấp cái nhìn toàn diện về cách hệ thống hoạt động từ A-Z!
