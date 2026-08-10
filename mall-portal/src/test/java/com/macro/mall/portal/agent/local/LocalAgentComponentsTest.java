package com.macro.mall.portal.agent.local;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.macro.mall.agent.application.AgentApplicationException;
import com.macro.mall.agent.domain.model.CommerceModels.CartCandidate;
import com.macro.mall.agent.domain.model.CommerceModels.MemberPreferences;
import com.macro.mall.agent.domain.model.ProductModels.ProductSearchCriteria;
import com.macro.mall.agent.domain.model.ProductModels.ProductSort;
import com.macro.mall.agent.domain.port.CurrentMemberPort;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

class LocalAgentComponentsTest {

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void catalogUsesCorrectChineseDataAndFrozenFilteringSortingAndDetailOrder() {
        Clock clock = Clock.fixed(Instant.parse("2026-08-08T00:00:00Z"), ZoneOffset.UTC);
        LocalProductCatalogAdapter catalog = new LocalProductCatalogAdapter(clock);

        var products = catalog.search(new ProductSearchCriteria("笔记本", null, 7L,
                new BigDecimal("6800"), new BigDecimal("7500"), ProductSort.PRICE_DESC, 0, 20));

        assertThat(products).extracting(product -> product.productId())
                .containsExactly(1003L, 1002L, 1001L);
        assertThat(products).allMatch(product -> product.inStock()
                && !product.name().contains("�"));
        assertThat(catalog.details(List.of(1002L, 1001L, 1002L)))
                .extracting(detail -> detail.productId()).containsExactly(1002L, 1001L);
        assertThat(catalog.details(List.of(1001L)).get(0).observedAt())
                .isEqualTo(clock.instant());
    }

    @Test
    void genericComputerKeywordFindsAffordableLaptopsOnTheFirstPage() {
        LocalProductCatalogAdapter catalog = new LocalProductCatalogAdapter(Clock.systemUTC());

        var products = catalog.search(new ProductSearchCriteria("电脑", null, null,
                BigDecimal.ZERO, new BigDecimal("8000"), ProductSort.RELEVANCE, 0, 10));

        assertThat(products).extracting(product -> product.productId())
                .containsExactly(1001L, 1002L, 1003L);
    }

    @Test
    void promotionAppliesQuantityOnceAndOnlyDocumentedThresholdCoupon() {
        LocalProductCatalogAdapter catalog = new LocalProductCatalogAdapter(Clock.systemUTC());
        LocalPromotionAdapter promotions = new LocalPromotionAdapter(catalog, Clock.systemUTC());

        var threshold = promotions.quote(1L, List.of(new CartCandidate(1001L, 10011L, 1)));
        var below = promotions.quote(1L, List.of(new CartCandidate(2004L, 20041L, 2)));

        assertThat(threshold.originalAmount()).isEqualByComparingTo("6899");
        assertThat(threshold.payableAmount()).isEqualByComparingTo("6599");
        assertThat(threshold.appliedPromotions()).containsExactly("会员券满6800减300");
        assertThat(below.originalAmount()).isEqualByComparingTo("4998");
        assertThat(below.payableAmount()).isEqualByComparingTo("4998");
        assertThatThrownBy(() -> promotions.quote(1L,
                List.of(new CartCandidate(9999L, 99991L, 1))))
                .isInstanceOf(AgentApplicationException.class);
    }

    @Test
    void preferencesAndCacheAreDefensiveAndExpireAgainstInjectedClock() {
        MutableClock clock = new MutableClock(Instant.parse("2026-08-08T00:00:00Z"));
        LocalPreferenceCacheAdapter cache = new LocalPreferenceCacheAdapter(clock);
        LocalMemberPreferenceAdapter preferences = new LocalMemberPreferenceAdapter(cache);
        MemberPreferences input = new MemberPreferences(Set.of(2L), Set.of(7L),
                new BigDecimal("7000"), Map.of("color", "黑色"));

        preferences.replaceAuthorizedPreferences(1L, input);
        assertThat(preferences.findAuthorizedPreferences(1L)).isEqualTo(input);
        assertThatThrownBy(() -> preferences.findAuthorizedPreferences(1L).brandIds().add(3L))
                .isInstanceOf(UnsupportedOperationException.class);

        cache.put(1L, input, Duration.ofSeconds(5));
        clock.advance(Duration.ofSeconds(6));
        assertThat(cache.get(1L)).isEmpty();
        preferences.clear(1L);
        assertThat(preferences.findAuthorizedPreferences(1L)).isEqualTo(MemberPreferences.empty());
    }

    @Test
    void syntheticIdentityIgnoresRequestIdentityAndClearsAfterSuccessAndFailure() throws Exception {
        LocalMemberAuthenticationFilter filter = new LocalMemberAuthenticationFilter();
        CurrentMemberPort members = LocalAgentPortsConfiguration.currentMemberFromSecurityContext();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/agent/conversations");
        request.addHeader("X-Member-Id", "999");
        request.setParameter("memberId", "888");
        AtomicReference<Long> observed = new AtomicReference<>();

        filter.doFilter(request, new MockHttpServletResponse(),
                (req, response) -> observed.set(members.requireMemberId()));

        assertThat(observed.get()).isEqualTo(1L);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThatThrownBy(members::requireMemberId)
                .isInstanceOf(InsufficientAuthenticationException.class);

        assertThatThrownBy(() -> filter.doFilter(new MockHttpServletRequest(),
                new MockHttpServletResponse(), new MockFilterChain() {
                    @Override
                    public void doFilter(jakarta.servlet.ServletRequest req,
                                         jakarta.servlet.ServletResponse res) {
                        throw new IllegalStateException("boom");
                    }
                })).isInstanceOf(IllegalStateException.class);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void productionProfileDoesNotCreateSyntheticIdentityOrLocalPorts() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.getEnvironment().setActiveProfiles("prod");
            context.register(LocalAgentPortsConfiguration.class,
                    LocalMemberAuthenticationFilter.class);
            context.refresh();

            assertThat(context.getBeansOfType(LocalMemberAuthenticationFilter.class)).isEmpty();
            assertThat(context.getBeansOfType(LocalCurrentMemberPort.class)).isEmpty();
            assertThat(context.getBeansOfType(LocalProductCatalogAdapter.class)).isEmpty();
        }
    }

    static final class MutableClock extends Clock {
        private final AtomicReference<Instant> instant;

        MutableClock(Instant initial) {
            this.instant = new AtomicReference<>(initial);
        }

        void advance(Duration duration) {
            instant.updateAndGet(value -> value.plus(duration));
        }

        @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return this; }
        @Override public Instant instant() { return instant.get(); }
    }
}
