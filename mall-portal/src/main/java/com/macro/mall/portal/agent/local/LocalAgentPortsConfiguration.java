package com.macro.mall.portal.agent.local;

import com.macro.mall.agent.domain.port.CartPort;
import com.macro.mall.agent.domain.port.CurrentMemberPort;
import com.macro.mall.agent.domain.port.MemberPreferencePort;
import com.macro.mall.agent.domain.port.PromotionPort;
import java.time.Clock;
import javax.sql.DataSource;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.transaction.PlatformTransactionManager;

@Configuration(proxyBeanMethods = false)
@Profile("local")
public class LocalAgentPortsConfiguration {

    @Bean
    LocalMemberAuthenticationFilter localMemberAuthenticationFilter() {
        return new LocalMemberAuthenticationFilter();
    }

    @Bean
    FilterRegistrationBean<LocalMemberAuthenticationFilter> localMemberFilterRegistration(
            LocalMemberAuthenticationFilter filter) {
        FilterRegistrationBean<LocalMemberAuthenticationFilter> registration =
                new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }

    @Bean
    @Order(0)
    SecurityFilterChain localAgentSecurityFilterChain(HttpSecurity http,
            LocalMemberAuthenticationFilter filter) throws Exception {
        http.securityMatcher("/agent/**")
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(configurer -> configurer
                        .sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(registry -> registry.anyRequest().authenticated())
                .addFilterAfter(filter, SecurityContextHolderFilter.class);
        return http.build();
    }

    @Bean
    CurrentMemberPort localCurrentMemberPort() {
        return currentMemberFromSecurityContext();
    }

    static CurrentMemberPort currentMemberFromSecurityContext() {
        return new LocalCurrentMemberPort();
    }

    @Bean
    LocalProductCatalogAdapter localProductCatalogAdapter(Clock clock) {
        return new LocalProductCatalogAdapter(clock);
    }

    @Bean
    PromotionPort localPromotionPort(LocalProductCatalogAdapter catalog, Clock clock) {
        return new LocalPromotionAdapter(catalog, clock);
    }

    @Bean
    LocalPreferenceCacheAdapter localPreferenceCacheAdapter(Clock clock) {
        return new LocalPreferenceCacheAdapter(clock);
    }

    @Bean
    MemberPreferencePort localMemberPreferencePort(LocalPreferenceCacheAdapter cache) {
        return new LocalMemberPreferenceAdapter(cache);
    }

    @Bean
    CartPort localCartPort(DataSource source, PlatformTransactionManager transactions,
                           CurrentMemberPort currentMember, LocalProductCatalogAdapter catalog,
                           Clock clock) {
        return new LocalCartAdapter(source, transactions, currentMember, catalog, clock);
    }

    @Bean
    @Profile("agent-mock")
    ChatModel localDeterministicChatModel() {
        return new LocalDeterministicChatModel();
    }
}
