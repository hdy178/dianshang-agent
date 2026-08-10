package com.macro.mall.portal.provider;

import java.time.Clock;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
@ConditionalOnProperty(name = "mall.sms.provider", havingValue = "sandbox", matchIfMissing = true)
public class SandboxSmsProvider implements SmsProvider {
    private final SmsDeliveryAuditRepository audit;
    private final Clock clock;
    private final boolean exposeCode;

    @Autowired
    public SandboxSmsProvider(SmsDeliveryAuditRepository audit,
                              Clock clock,
                              @Value("${mall.sms.expose-code:false}") boolean exposeCode) {
        this.audit = audit;
        this.clock = clock;
        this.exposeCode = exposeCode;
    }

    public SandboxSmsProvider(DataSource dataSource, Clock clock, boolean exposeCode) {
        this(new SmsDeliveryAuditRepository(dataSource, 60), clock, exposeCode);
    }

    @Override
    public SmsDelivery sendVerificationCode(String telephone, String code, String purpose) {
        String normalizedPurpose = SmsValidation.validate(telephone, code, purpose);
        audit.assertSendAllowed(telephone, clock);
        long id = audit.recordDelivered(telephone, normalizedPurpose, "SANDBOX", code, null, clock);
        return new SmsDelivery(id, telephone, normalizedPurpose,
                "SANDBOX_DELIVERED", exposeCode ? code : null);
    }

    public boolean exposesCode() {
        return exposeCode;
    }

}
