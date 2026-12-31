package me.unknownskittle.saturnic.api.core.config.model;

import me.unknownskittle.saturnic.api.core.config.ConfigMode;

import java.time.LocalDateTime;

public record ConfigMeta(
        String author,
        String clientVersion,
        LocalDateTime createdAt,
        ConfigMode mode
) {}
