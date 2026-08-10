package com.macro.mall.portal.provider;

import com.macro.mall.common.exception.ApiException;

public class SmsDeliveryException extends ApiException {

    public SmsDeliveryException(String message) {
        super(message);
    }

    public SmsDeliveryException(String message, Throwable cause) {
        super(message, cause);
    }
}
