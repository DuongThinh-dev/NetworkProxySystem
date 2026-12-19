package com.networkproxy.service;

import com.networkproxy.auth.AdminPrincipal;
import com.networkproxy.dto.ClientSummary;
import com.networkproxy.dto.PageResponse;
import com.networkproxy.exception.ApiException;
import com.networkproxy.repository.ClientRepository;
import com.networkproxy.repository.DeviceAliasRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
public class ClientService {

    private final ClientRepository clientRepository;
    private final DeviceAliasRepository deviceAliasRepository;
    private final AuditService auditService;

    public ClientService(
            ClientRepository clientRepository,
            DeviceAliasRepository deviceAliasRepository,
            AuditService auditService
    ) {
        this.clientRepository = clientRepository;
        this.deviceAliasRepository = deviceAliasRepository;
        this.auditService = auditService;
    }

    public PageResponse<ClientSummary> list(String q, int page, int size) {
        return clientRepository.findPage(
                q,
                Pagination.page(page),
                Pagination.size(size));
    }

    public void rename(String clientIp, String displayName, AdminPrincipal principal) {
        String ip = normalizeClientIp(clientIp);
        if (!clientRepository.existsClientIp(ip)) {
            throw new ApiException(HttpStatus.NOT_FOUND,
                    "Không tìm thấy client " + ip);
        }
        String name = normalizeDisplayName(displayName);
        deviceAliasRepository.upsert(ip, name);
        auditService.record(principal, "UPDATE", "DEVICE_ALIAS", null,
                "Đặt tên thiết bị " + ip + ": " + name);
    }

    public void clearAlias(String clientIp, AdminPrincipal principal) {
        String ip = normalizeClientIp(clientIp);
        int deleted = deviceAliasRepository.delete(ip);
        if (deleted > 0) {
            auditService.record(principal, "DELETE", "DEVICE_ALIAS", null,
                    "Xóa tên thủ công của thiết bị " + ip);
        }
    }

    private static String normalizeClientIp(String value) {
        if (value == null || value.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Client IP không hợp lệ");
        }
        String ip = value.trim();
        if (ip.length() > 45) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Client IP tối đa 45 ký tự");
        }
        return ip;
    }

    private static String normalizeDisplayName(String value) {
        if (value == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Tên thiết bị không được để trống");
        }
        String name = value.replaceAll("\\p{Cntrl}+", " ")
                .trim()
                .replaceAll("\\s+", " ");
        if (name.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Tên thiết bị không được để trống");
        }
        if (name.length() > 128) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Tên thiết bị tối đa 128 ký tự");
        }
        return name;
    }
}
