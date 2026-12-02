// Copyright (c) 2026 AccelByte Inc. All Rights Reserved.
// This is licensed software from AccelByte Inc, for limitations
// and restrictions contact your company contract manager.

package net.accelbyte.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.google.protobuf.Empty;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.sdk.testing.junit5.OpenTelemetryExtension;
import io.opentelemetry.sdk.trace.data.SpanData;
import net.accelbyte.iam.account.UserThirdPartyLoggedIn;
import net.accelbyte.observability.Telemetry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;

/**
 * The handler grants the configured item to the user in the event, records the event's identity on
 * its span and never logs the event itself. A failed grant is reported once and returned as
 * INTERNAL.
 */
public class ThirdPartyLoginHandlerTests {

    @RegisterExtension
    static final OpenTelemetryExtension otel = OpenTelemetryExtension.create();

    private static final String ITEM_ID = "item-1";
    private static final UserThirdPartyLoggedIn EVENT = UserThirdPartyLoggedIn.newBuilder()
            .setId("event-1")
            .setName("userThirdPartyLoggedIn")
            .setNamespace("my-namespace")
            .setUserId("user-1")
            .setTraceId("ags-trace-1")
            .build();

    private final Logger log = (Logger) LoggerFactory.getLogger(ThirdPartyLoginHandler.class);
    private final ListAppender<ILoggingEvent> logs = new ListAppender<>();
    private final EntitlementService entitlementService = mock(EntitlementService.class);
    @SuppressWarnings("unchecked")
    private final StreamObserver<Empty> responseObserver = mock(StreamObserver.class);
    private ThirdPartyLoginHandler handler;

    @BeforeEach
    void setUp() {
        handler = new ThirdPartyLoginHandler(ITEM_ID, entitlementService);
        logs.start();
        log.addAppender(logs);
    }

    @AfterEach
    void stopCapturing() {
        log.detachAppender(logs);
    }

    @Test
    void anEventGrantsTheItemAndIsRecordedOnTheSpanButNeverLogged() {
        handler.onMessage(EVENT, responseObserver);

        verify(entitlementService).grantEntitlement("user-1", ITEM_ID);
        verify(responseObserver).onCompleted();

        SpanData span = otel.getSpans().get(0);
        assertEquals("ThirdPartyLoginHandler.OnMessage", span.getName());
        assertEquals("event-1", span.getAttributes().get(Telemetry.MESSAGING_MESSAGE_ID));
        assertEquals("userThirdPartyLoggedIn", span.getAttributes().get(Telemetry.EXTEND_EVENT_NAME));
        assertEquals("my-namespace", span.getAttributes().get(Telemetry.AGS_NAMESPACE));
        assertEquals("user-1", span.getAttributes().get(Telemetry.AGS_USER_ID));
        assertEquals("ags-trace-1", span.getAttributes().get(Telemetry.AGS_TRACE_ID));

        assertEquals(1, logs.list.size());
        assertEquals("received an event", logs.list.get(0).getFormattedMessage());
        for (ILoggingEvent line : logs.list) {
            assertFalse(line.getFormattedMessage().contains("user-1"), "the event was logged");
        }
    }

    @Test
    void aFailedGrantIsReportedOnceAndReturnedAsInternal() {
        doThrow(new IllegalStateException("platform unavailable"))
                .when(entitlementService).grantEntitlement("user-1", ITEM_ID);

        handler.onMessage(EVENT, responseObserver);

        ArgumentCaptor<Throwable> error = ArgumentCaptor.forClass(Throwable.class);
        verify(responseObserver).onError(error.capture());
        verify(responseObserver, never()).onCompleted();
        verify(responseObserver, never()).onNext(any());
        assertEquals(Status.Code.INTERNAL, Status.fromThrowable(error.getValue()).getCode());

        assertEquals(StatusCode.ERROR, otel.getSpans().get(0).getStatus().getStatusCode());
        assertEquals(1, logs.list.stream().filter(line -> line.getLevel() == Level.ERROR).count());
    }
}
