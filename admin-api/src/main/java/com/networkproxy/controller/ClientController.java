package com.networkproxy.controller;

import com.networkproxy.auth.AdminPrincipal;
import com.networkproxy.auth.AuthInterceptor;
import com.networkproxy.dto.ClientSummary;
import com.networkproxy.dto.DeviceAliasRequest;
import com.networkproxy.dto.PageResponse;
import com.networkproxy.service.ClientService;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/clients")
public class ClientController {

    private final ClientService clientService;

    public ClientController(ClientService clientService) {
        this.clientService = clientService;
    }

    @GetMapping
    public PageResponse<ClientSummary> list(
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return clientService.list(q, page, size);
    }

    @PutMapping("/{clientIp}/alias")
    public ResponseEntity<Void> rename(
            @PathVariable String clientIp,
            @Valid @RequestBody DeviceAliasRequest request,
            HttpSession session
    ) {
        clientService.rename(clientIp, request.displayName(), principal(session));
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{clientIp}/alias")
    public ResponseEntity<Void> clearAlias(
            @PathVariable String clientIp,
            HttpSession session
    ) {
        clientService.clearAlias(clientIp, principal(session));
        return ResponseEntity.noContent().build();
    }

    private AdminPrincipal principal(HttpSession session) {
        return (AdminPrincipal) session.getAttribute(AuthInterceptor.SESSION_KEY);
    }
}
