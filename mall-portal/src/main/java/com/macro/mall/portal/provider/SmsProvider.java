package com.macro.mall.portal.provider;

public interface SmsProvider {

    SmsDelivery sendVerificationCode(String telephone, String code, String purpose);

    record SmsDelivery(long deliveryId, String telephone, String purpose,
                       String status, String clientCode) {
    }
}
