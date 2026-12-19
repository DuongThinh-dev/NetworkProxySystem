package com.networkproxy.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record DeviceAliasRequest(
        @NotBlank(message = "Tên thiết bị không được để trống")
        @Size(max = 128, message = "Tên thiết bị tối đa 128 ký tự")
        String displayName
) {
}
