package com.macro.mall.agent.infrastructure.persistence;

import com.macro.mall.agent.config.AgentCoreConfiguration;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Import;

@SpringBootConfiguration
@EnableAutoConfiguration
@Import(AgentCoreConfiguration.class)
@ComponentScan(basePackages = "com.macro.mall.agent.infrastructure.persistence")
class AgentPersistenceTestApplication {
}
