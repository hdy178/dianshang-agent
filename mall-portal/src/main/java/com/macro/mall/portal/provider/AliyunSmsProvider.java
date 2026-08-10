package com.macro.mall.portal.provider;

import java.time.Clock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

@Service
@ConditionalOnProperty(name = "mall.sms.provider", havingValue = "aliyun")
public class AliyunSmsProvider implements SmsProvider {
    private final SmsDeliveryAuditRepository audit;
    private final AliyunSmsGateway gateway;
    private final Clock clock;
    private final String signName;
    private final String templateCode;

    public AliyunSmsProvider(SmsDeliveryAuditRepository audit,
                             AliyunSmsGateway gateway,
                             Clock clock,
                             @Value("${mall.sms.aliyun.sign-name:}") String signName,
                             @Value("${mall.sms.aliyun.template-code:}") String templateCode) {
        if (signName.isBlank() || templateCode.isBlank()) {
            throw new IllegalArgumentException("ALIYUN_SMS_TEMPLATE_REQUIRED");
        }
        this.audit = audit;
        this.gateway = gateway;
        this.clock = clock;
        this.signName = signName;
        this.templateCode = templateCode;
    }

    @Override
    public SmsDelivery sendVerificationCode(String telephone, String code, String purpose) {
        String normalizedPurpose = SmsValidation.validate(telephone, code, purpose);
        audit.assertSendAllowed(telephone, clock);
        try {
            String messageId = gateway.send(telephone, signName, templateCode, code);
            long id = audit.recordDelivered(telephone, normalizedPurpose, "ALIYUN", code,
                    messageId, clock);
            return new SmsDelivery(id, telephone, normalizedPurpose, "DELIVERED", null);
        } catch (SmsDeliveryException e) {
            audit.recordFailed(telephone, normalizedPurpose, "ALIYUN", code, clock);
            throw e;
        }
    }
}
