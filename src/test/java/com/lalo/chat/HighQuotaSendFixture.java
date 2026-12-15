package com.lalo.chat;

import org.springframework.test.context.TestPropertySource;

/** m11 Q5: only the concurrency tests raise message-send. Spring replaces the whole list, so set every field (F3). */
@TestPropertySource(
        properties = {
            "lalo.rate-limits.policies.message-send.key=user",
            "lalo.rate-limits.policies.message-send.limits[0].capacity=10000",
            "lalo.rate-limits.policies.message-send.limits[0].period=1s",
            "lalo.rate-limits.policies.message-send.limits[1].capacity=10000",
            "lalo.rate-limits.policies.message-send.limits[1].period=1m"
        })
abstract class HighQuotaSendFixture extends SendFixture {}
