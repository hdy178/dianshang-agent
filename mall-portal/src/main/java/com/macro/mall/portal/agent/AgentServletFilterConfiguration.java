package com.macro.mall.portal.agent;

import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AgentServletFilterConfiguration {

    @Bean
    FilterRegistrationBean<AgentServletRateLimitFilter> agentRateLimitFilterRegistration(
            AgentServletRateLimitFilter filter) {
        FilterRegistrationBean<AgentServletRateLimitFilter> registration =
                new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }
}
