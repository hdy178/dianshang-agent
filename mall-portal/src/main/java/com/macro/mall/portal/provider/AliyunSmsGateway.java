package com.macro.mall.portal.provider;

import com.aliyun.dysmsapi20170525.Client;
import com.aliyun.dysmsapi20170525.models.SendSmsRequest;
import com.aliyun.dysmsapi20170525.models.SendSmsResponse;
import com.aliyun.teaopenapi.models.Config;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "mall.sms.provider", havingValue = "aliyun")
public class AliyunSmsGateway {
    private final Client client;

    public AliyunSmsGateway(@Value("${mall.sms.aliyun.access-key-id:}") String accessKeyId,
                            @Value("${mall.sms.aliyun.access-key-secret:}") String accessKeySecret,
                            @Value("${mall.sms.aliyun.endpoint:dysmsapi.aliyuncs.com}") String endpoint)
            throws Exception {
        if (accessKeyId.isBlank() || accessKeySecret.isBlank()) {
            throw new IllegalArgumentException("ALIYUN_SMS_CREDENTIALS_REQUIRED");
        }
        Config config = new Config()
                .setAccessKeyId(accessKeyId)
                .setAccessKeySecret(accessKeySecret)
                .setEndpoint(endpoint);
        this.client = new Client(config);
    }

    AliyunSmsGateway(Client client) {
        this.client = client;
    }

    public String send(String telephone, String signName, String templateCode, String code) {
        SendSmsRequest request = new SendSmsRequest()
                .setPhoneNumbers(telephone)
                .setSignName(signName)
                .setTemplateCode(templateCode)
                .setTemplateParam("{\"code\":\"" + code + "\"}");
        try {
            SendSmsResponse response = client.sendSms(request);
            if (response == null || response.getBody() == null
                    || !"OK".equalsIgnoreCase(response.getBody().getCode())) {
                throw new SmsDeliveryException("SMS_PROVIDER_REJECTED");
            }
            String messageId = response.getBody().getBizId();
            return messageId == null || messageId.isBlank()
                    ? response.getBody().getRequestId() : messageId;
        } catch (SmsDeliveryException e) {
            throw e;
        } catch (Exception e) {
            throw new SmsDeliveryException("SMS_PROVIDER_UNAVAILABLE", e);
        }
    }
}
