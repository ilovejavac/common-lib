package com.dev.lib.security.filter;

import com.dev.lib.security.TokenException;
import com.dev.lib.security.util.ClientInfoExtractor;
import com.dev.lib.security.util.SecurityContextHolder;
import com.dev.lib.security.util.UserDetails;
import com.dev.lib.security.web.UserContextHeaders;
import com.dev.lib.util.StringUtils;
import com.dev.lib.web.model.ServerResponse;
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
public class UserContextFilter extends OncePerRequestFilter implements Ordered {

	public static final int ORDER = SecurityFilterOrder.USER_CONTEXT;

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

		try {
			SecurityContextHolder.withAnonymous(() -> {
				try {
					setContextInfo(request);
				} catch (TokenException ex) {
					ServerResponse.fail(ex.getCoder(), ex.getMsger()).to(response);
					return;
				}

				try {
					filterChain.doFilter(request, response);
				} catch (IOException | ServletException ex) {
					throw new FilterChainException(ex);
				}
			});
		} catch (FilterChainException ex) {
			Throwable cause = ex.getCause();
			if (cause instanceof IOException ioException) {
				throw ioException;
			}
			if (cause instanceof ServletException servletException) {
				throw servletException;
			}
			throw ex;
		}
	}

	private void setContextInfo(HttpServletRequest request) {

		UserContextHeaders.from(request).ifPresent(user -> {
			fillMissingClientInfo(request, user);
			SecurityContextHolder.set(user);
		});
	}

	private void fillMissingClientInfo(HttpServletRequest request, UserDetails userDetail) {

		if (StringUtils.isBlank(userDetail.getClientIp())) {
			userDetail.setClientIp(ClientInfoExtractor.getClientIp(request));
		}
		if (StringUtils.isBlank(userDetail.getClientType())) {
			userDetail.setClientType(ClientInfoExtractor.getClientType(request));
		}
		if (StringUtils.isBlank(userDetail.getDeviceId())) {
			userDetail.setDeviceId(request.getHeader("X-Device-Id"));
		}
	}

	private static class FilterChainException extends RuntimeException {

		private FilterChainException(Exception cause) {

			super(cause);
		}
	}
}
