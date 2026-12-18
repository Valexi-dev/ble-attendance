package com.example.ble_attendance_backend.dto;

import jakarta.validation.constraints.NotNull;

public record ClassroomSettingsRequest(
        @NotNull(message = "joinOpen is required") Boolean joinOpen) {
}
