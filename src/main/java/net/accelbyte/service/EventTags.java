// Copyright (c) 2026 AccelByte Inc. All Rights Reserved.
// This is licensed software from AccelByte Inc, for limitations
// and restrictions contact your company contract manager.

package net.accelbyte.service;

import io.opentelemetry.api.trace.Span;
import net.accelbyte.observability.Telemetry;

/**
 * Puts the identity of the AGS event being handled on a span. The event's payload is never
 * recorded: it can hold user data.
 */
final class EventTags {

    private EventTags() {}

    static void tag(Span span, String id, String name, String namespace, String userId, String agsTraceId) {
        span.setAttribute(Telemetry.MESSAGING_MESSAGE_ID, id);
        span.setAttribute(Telemetry.EXTEND_EVENT_NAME, name);
        span.setAttribute(Telemetry.AGS_NAMESPACE, namespace);
        span.setAttribute(Telemetry.AGS_USER_ID, userId);
        if (!agsTraceId.isEmpty()) {
            span.setAttribute(Telemetry.AGS_TRACE_ID, agsTraceId);
        }
    }
}
