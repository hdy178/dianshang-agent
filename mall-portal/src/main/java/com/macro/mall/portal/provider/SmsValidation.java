package com.macro.mall.portal.provider;

import java.util.List;

final class SmsValidation {
    private static final List<String> PURPOSES = List.of("REGISTER", "RESET_PASSWORD", "LOGIN");

    private SmsValidation() {
    }

    static String validate(String telephone, String code, String purpose) {
        if (telephone == null || !telephone.matches("1[3-9]\\d{9}")) {
            throw new IllegalArgumentException("INVALID_TELEPHONE");
        }
        if (code == null || !code.matches("\\d{6}")) {
            throw new IllegalArgumentException("INVALID_VERIFICATION_CODE");
        }
        String normalizedPurpose = purpose == null ? "" : purpose.toUpperCase();
        if (!PURPOSES.contains(normalizedPurpose)) {
            throw new IllegalArgumentException("INVALID_SMS_PURPOSE");
        }
        return normalizedPurpose;
    }
}
