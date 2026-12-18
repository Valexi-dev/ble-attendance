package com.example.ble_attendance_backend.dto;

import java.time.Instant;

public record QrResponse(Long sessionId, String token, String payload, String expiresAt, int refreshAfterSeconds) {
}
