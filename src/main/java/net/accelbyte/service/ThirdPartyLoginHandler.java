package net.accelbyte.service;

import com.google.protobuf.Empty;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.context.Scope;
import lombok.extern.slf4j.Slf4j;
import net.accelbyte.iam.account.UserAuthenticationUserThirdPartyLoggedInServiceGrpc;
import net.accelbyte.iam.account.UserThirdPartyLoggedIn;
import net.accelbyte.observability.Obs;
import org.lognet.springboot.grpc.GRpcService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;

@Slf4j
@GRpcService
public class ThirdPartyLoginHandler extends UserAuthenticationUserThirdPartyLoggedInServiceGrpc.UserAuthenticationUserThirdPartyLoggedInServiceImplBase {
    private final String itemIdToGrant;
    private final EntitlementService entitlementService;

    @Autowired
    public ThirdPartyLoginHandler(
        @Value("${app.config.item_id_to_grant}") String itemIdToGrant,
        EntitlementService entitlementService
    ) {
        this.itemIdToGrant = itemIdToGrant;
        this.entitlementService = entitlementService;
        log.info("ThirdPartyLoginHandler initialized");
    }

    @Override
    public void onMessage(UserThirdPartyLoggedIn request, StreamObserver<Empty> responseObserver) {
        Span span = Obs.startSpan("ThirdPartyLoginHandler.OnMessage");
        try (Scope scope = span.makeCurrent()) {
            EventTags.tag(span, request.getId(), request.getName(), request.getNamespace(),
                    request.getUserId(), request.getTraceId());
            // The event's identity is on the span; the event itself is never logged.
            log.info("received an event");

            try {
                entitlementService.grantEntitlement(request.getUserId(), itemIdToGrant);
            } catch (RuntimeException e) {
                Obs.recordError(log, e, "failed to grant entitlement");
                responseObserver.onError(Status.INTERNAL
                        .withDescription("failed to grant entitlement: " + e.getMessage())
                        .asRuntimeException());
                return;
            }

            responseObserver.onNext(Empty.getDefaultInstance());
            responseObserver.onCompleted();
        } finally {
            span.end();
        }
    }
}

