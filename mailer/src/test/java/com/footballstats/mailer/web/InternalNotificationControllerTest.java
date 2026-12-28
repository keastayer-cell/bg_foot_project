package com.footballstats.mailer.web;

import com.footballstats.mailer.service.NotificationProcessingService;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class InternalNotificationControllerTest {
    @Test void processRequiresConfiguredMatchingToken() {
        var service = mock(NotificationProcessingService.class);
        var controller = new InternalNotificationController(service, "test-key");
        assertThat(new InternalNotificationController(service, "").processQueueNow("").getStatusCode().value()).isEqualTo(403);
        assertThat(controller.processQueueNow("").getStatusCode().value()).isEqualTo(403);
        assertThat(controller.processQueueNow("other").getStatusCode().value()).isEqualTo(403);
        verifyNoInteractions(service);
        assertThat(controller.processQueueNow("test-key").getStatusCode().value()).isEqualTo(202);
        verify(service).processPendingEvents();
    }
}
