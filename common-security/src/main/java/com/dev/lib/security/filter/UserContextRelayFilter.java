package com.dev.lib.security.filter;

import com.dev.lib.security.util.SecurityContextHolder;
import com.dev.lib.security.util.UserDetails;
import com.dev.lib.security.web.HeaderRewriteRequestWrapper;
import com.dev.lib.security.web.UserContextHeaders;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.jspecify.annotations.NonNull;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Component
public class UserContextRelayFilter extends OncePerRequestFilter implements Ordered {

	public static final int ORDER = SecurityFilterOrder.USER_CONTEXT_RELAY;

	@Override
	public int getOrder() {

		return ORDER;
	}

	@Override
	protected void doFilterInternal(
			@NonNull HttpServletRequest request,
			@NonNull HttpServletResponse response,
			@NonNull FilterChain filterChain
	                               ) throws ServletException, IOException {

		if (!SecurityContextHolder.isLogin()) {
			filterChain.doFilter(request, response);
			return;
		}

		UserDetails user = SecurityContextHolder.get();
		HeaderRewriteRequestWrapper wrappedRequest = new HeaderRewriteRequestWrapper(
				request,
				UserContextHeaders.names(),
				UserContextHeaders.toHeaders(user)
		);

		filterChain.doFilter(wrappedRequest, response);
	}
}
