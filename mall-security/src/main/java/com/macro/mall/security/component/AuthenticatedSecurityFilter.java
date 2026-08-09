package com.macro.mall.security.component;

import jakarta.servlet.Filter;

/** Extension point for application filters that must run after JWT authentication. */
public interface AuthenticatedSecurityFilter extends Filter {
}
