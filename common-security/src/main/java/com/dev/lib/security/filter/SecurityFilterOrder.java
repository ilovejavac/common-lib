package com.dev.lib.security.filter;

public final class SecurityFilterOrder {

	public static final int USER_CONTEXT = 10000;

	public static final int JWT_AUTH = 10001;

	public static final int USER_CONTEXT_RELAY = 10011;

	private SecurityFilterOrder() {
	}
}
