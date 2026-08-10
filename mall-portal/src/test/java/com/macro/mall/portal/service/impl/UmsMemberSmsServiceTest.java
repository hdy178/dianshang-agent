package com.macro.mall.portal.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.matches;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.macro.mall.portal.provider.SmsDeliveryException;
import com.macro.mall.portal.provider.SmsProvider;
import com.macro.mall.portal.service.UmsMemberCacheService;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.test.util.ReflectionTestUtils;

class UmsMemberSmsServiceTest {

    @Test
    void cachesTheCodeOnlyAfterTheProviderAcceptsDelivery() {
        UmsMemberCacheService cache = mock(UmsMemberCacheService.class);
        SmsProvider provider = mock(SmsProvider.class);
        UmsMemberServiceImpl service = new UmsMemberServiceImpl();
        ReflectionTestUtils.setField(service, "memberCacheService", cache);
        ReflectionTestUtils.setField(service, "smsProvider", provider);
        when(provider.sendVerificationCode("13800000000", "123456", "REGISTER"))
                .thenReturn(new SmsProvider.SmsDelivery(9L, "13800000000", "REGISTER",
                        "DELIVERED", null));

        String result = service.deliverAuthCode("13800000000", "123456");

        assertThat(result).isEqualTo("SENT");
        InOrder order = inOrder(provider, cache);
        order.verify(provider).sendVerificationCode("13800000000", "123456", "REGISTER");
        order.verify(cache).setAuthCode("13800000000", "123456");
    }

    @Test
    void doesNotCacheACodeRejectedByTheProvider() {
        UmsMemberCacheService cache = mock(UmsMemberCacheService.class);
        SmsProvider provider = mock(SmsProvider.class);
        UmsMemberServiceImpl service = new UmsMemberServiceImpl();
        ReflectionTestUtils.setField(service, "memberCacheService", cache);
        ReflectionTestUtils.setField(service, "smsProvider", provider);
        when(provider.sendVerificationCode("13800000000", "123456", "REGISTER"))
                .thenThrow(new SmsDeliveryException("SMS_PROVIDER_REJECTED"));

        assertThatThrownBy(() -> service.deliverAuthCode("13800000000", "123456"))
                .isInstanceOf(SmsDeliveryException.class)
                .hasMessage("SMS_PROVIDER_REJECTED");
        verify(cache, never()).setAuthCode(matches(".*"), matches(".*"));
    }
}
