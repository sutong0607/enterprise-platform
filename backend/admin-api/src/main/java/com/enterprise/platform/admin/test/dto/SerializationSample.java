package com.enterprise.platform.admin.test.dto;

import java.time.LocalDateTime;

/** Stage 2 self-test response for Long-to-String and date-time serialization checks. */
public record SerializationSample(Long id, LocalDateTime time) {}
