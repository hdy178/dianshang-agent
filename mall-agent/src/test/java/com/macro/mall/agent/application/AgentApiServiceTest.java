package com.macro.mall.agent.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.macro.mall.agent.domain.model.AgentEvent;
import com.macro.mall.agent.domain.model.CommerceModels.MemberPreferences;
import com.macro.mall.agent.domain.port.AgentEventRepository;
import com.macro.mall.agent.domain.port.AgentFeedbackRepository;
import com.macro.mall.agent.domain.port.AgentMessageRepository;
import com.macro.mall.agent.domain.port.MemberPreferencePort;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;
import reactor.test.StepVerifier;

@ExtendWith(MockitoExtension.class)
class AgentApiServiceTest {

    @Mock AgentMessageRepository messages;
    @Mock AgentEventRepository events;
    @Mock MemberPreferencePort preferences;
    @Mock AgentFeedbackRepository feedback;

    private final AgentClock clock = () -> Instant.parse("2026-08-08T10:00:00Z");

    @Test
    void replayWithoutHeaderStartsBeforeSequenceZeroAndNeverExecutesWork() {
        AgentEvent event = AgentEvents.started(7, 8, 0, "trace", clock.now());
        when(messages.existsOwned(7, 8, 42)).thenReturn(true);
        when(events.replayOwned(7, 8, 42, -1)).thenReturn(List.of(event));
        AgentEventReplayService service = new AgentEventReplayService(messages, events);

        StepVerifier.create(service.replay(7, 8, 42, null))
                .expectNext(event).verifyComplete();
        verify(events).replayOwned(7, 8, 42, -1);
    }

    @Test
    void replayHidesCrossOwnerMessageBeforeReadingEvents() {
        when(messages.existsOwned(7, 8, 99)).thenReturn(false);
        AgentEventReplayService service = new AgentEventReplayService(messages, events);

        assertThatThrownBy(() -> service.replay(7, 8, 99, "0"))
                .isInstanceOf(AgentApplicationException.class)
                .hasFieldOrPropertyWithValue("code", "MESSAGE_NOT_FOUND");
        verify(events, never()).replayOwned(7, 8, 99, 0);
    }

    @Test
    void preferenceConsentReplacesOnlyAuthorizedShapeAndDisableClears() {
        AgentPreferenceService service = new AgentPreferenceService(preferences);
        MemberPreferences empty = MemberPreferences.empty();

        assertThat(service.setConsent(42, true, empty)).isEqualTo(empty);
        assertThat(service.setConsent(42, false, empty)).isEqualTo(empty);

        verify(preferences).replaceAuthorizedPreferences(42, empty);
        verify(preferences).clear(42);
    }

    @Test
    void feedbackHidesOwnerMismatchAndMapsDuplicateToConflict() {
        AgentFeedbackService service = new AgentFeedbackService(feedback, clock);
        when(feedback.messageIsOwned(8, 42)).thenReturn(false);
        when(feedback.messageIsOwned(9, 42)).thenReturn(true);
        when(feedback.save(org.mockito.ArgumentMatchers.any()))
                .thenThrow(new DuplicateKeyException("duplicate"));

        assertThatThrownBy(() -> service.submit(8, 42, -1, "INCORRECT", null, null))
                .hasFieldOrPropertyWithValue("code", "MESSAGE_NOT_FOUND");
        assertThatThrownBy(() -> service.submit(9, 42, -1, "INCORRECT", null, null))
                .hasFieldOrPropertyWithValue("code", "FEEDBACK_ALREADY_EXISTS");
    }
}
