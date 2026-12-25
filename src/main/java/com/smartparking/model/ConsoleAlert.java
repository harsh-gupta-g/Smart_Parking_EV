package com.smartparking.model;

import com.smartparking.model.enums.AlertType;

public record ConsoleAlert(
        AlertType type,
        String codeTag,
        String message,
        String ticketCode,
        String sourceSpotCode,
        String targetSpotCode
) {
}

