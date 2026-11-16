package com.dev.lib.security.jwt;

import com.dev.lib.security.TokenException;
import com.dev.lib.security.filter.SecurityFilterOrder;
import com.dev.lib.security.service.TokenService;
import com.dev.lib.security.util.ClientInfoExtractor;
import com.dev.lib.security.util.SecurityContextHolder;
import com.dev.lib.security.util.UserDetails;
import com.dev.lib.util.StringUtils;
import com.dev.lib.web.model.ServerResponse;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.NonNull;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Component
@RequiredArgsConstructor
public class JwtAuthFilter extends OncePerRequestFilter implements Ordered {

	public static final int ORDER = SecurityFilterOrder.JWT_AUTH;

	private static final String AUTHORIZATION_HEADER = "Authorization";

	private static final String BEARER_PREFIX = "Bearer ";

	private final TokenService tokenService;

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

		if (!SecurityContextHolder.isAnonymous()) {
			filterChain.doFilter(request, response);
			return;
		}

		String token = extractToken(request);
		if (StringUtils.isBlank(token)) {
			filterChain.doFilter(request, response);
			return;
		}

		try {
			UserDetails userDetail = tokenService.parseToken(token);
			if (userDetail != null) {
				setContextUser(request, userDetail);
			}
		} catch (TokenException ex) {
			ServerResponse.fail(ex.getCoder(), ex.getMsger()).to(response);
			return;
		}

		filterChain.doFilter(request, response);
	}

	private String extractToken(HttpServletRequest request) {

		String bearerToken = request.getHeader(AUTHORIZATION_HEADER);
		return (bearerToken != null && bearerToken.startsWith(BEARER_PREFIX))
		       ? bearerToken.substring(BEARER_PREFIX.length())
		       : null;
	}

	private void setContextUser(HttpServletRequest request, UserDetails userDetail) {

		userDetail.setClientIp(ClientInfoExtractor.getClientIp(request));
		userDetail.setClientType(ClientInfoExtractor.getClientType(request));
		userDetail.setDeviceId(request.getHeader("X-Device-Id"));

		SecurityContextHolder.set(userDetail);
	}
}
