package com.macro.mall.portal.agent;

import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@ComponentScan(basePackages = AgentPortalConfiguration.AGENT_BASE_PACKAGE)
public class AgentPortalConfiguration {

    static final String AGENT_BASE_PACKAGE = "com.macro.mall.agent";
}
