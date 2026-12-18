package com.lalo.chat.internal.web;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

record AddMembersRequest(@NotNull @Size(min = 1, max = 50) List<@NotNull UUID> userIds) {}
