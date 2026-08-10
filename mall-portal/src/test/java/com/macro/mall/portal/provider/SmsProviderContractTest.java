package com.macro.mall.portal.provider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class SmsProviderContractTest {
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-08-10T03:00:00Z"), ZoneOffset.UTC);

    @Test
    void aliyunDeliveryDoesNotExposeTheVerificationCode() {
        SmsDeliveryAuditRepository audit = mock(SmsDeliveryAuditRepository.class);
        AliyunSmsGateway gateway = mock(AliyunSmsGateway.class);
        when(gateway.send("13800000000", "Mall商城", "SMS_123456", "482913"))
                .thenReturn("provider-message-id");
        when(audit.recordDelivered("13800000000", "REGISTER", "ALIYUN", "482913",
                "provider-message-id", CLOCK)).thenReturn(41L);
        SmsProvider provider = new AliyunSmsProvider(
                audit, gateway, CLOCK, "Mall商城", "SMS_123456");

        SmsProvider.SmsDelivery delivery = provider.sendVerificationCode(
                "13800000000", "482913", "REGISTER");

        assertThat(delivery.status()).isEqualTo("DELIVERED");
        assertThat(delivery.clientCode()).isNull();
        verify(audit).assertSendAllowed("13800000000", CLOCK);
    }

    @Test
    void aliyunProviderAuditsRejectedDeliveryWithoutLeakingTheCode() {
        SmsDeliveryAuditRepository audit = mock(SmsDeliveryAuditRepository.class);
        AliyunSmsGateway gateway = mock(AliyunSmsGateway.class);
        when(gateway.send("13800000000", "Mall商城", "SMS_123456", "482913"))
                .thenThrow(new SmsDeliveryException("SMS_PROVIDER_REJECTED"));
        SmsProvider provider = new AliyunSmsProvider(
                audit, gateway, CLOCK, "Mall商城", "SMS_123456");

        assertThatThrownBy(() -> provider.sendVerificationCode(
                "13800000000", "482913", "REGISTER"))
                .isInstanceOf(SmsDeliveryException.class)
                .hasMessage("SMS_PROVIDER_REJECTED");

        verify(audit).recordFailed("13800000000", "REGISTER", "ALIYUN", "482913", CLOCK);
    }
}
