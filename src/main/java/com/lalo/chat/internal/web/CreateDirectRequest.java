package com.lalo.chat.internal.web;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

record CreateDirectRequest(@NotNull UUID userId) {}
