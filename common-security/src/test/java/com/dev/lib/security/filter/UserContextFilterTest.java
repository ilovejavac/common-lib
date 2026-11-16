package com.dev.lib.security.filter;

import com.dev.lib.security.model.UserStatus;
import com.dev.lib.security.util.SecurityContextHolder;
import com.dev.lib.security.util.UserDetails;
import com.dev.lib.security.web.UserContextHeaders;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;

class UserContextFilterTest {

	private final UserContextFilter filter = new UserContextFilter();

	@AfterEach
	void tearDown() {

		SecurityContextHolder.clear();
	}

	@Test
	void gatewayHeadersShouldPopulateSecurityContext() throws Exception {

		MockHttpServletRequest request = request();
		request.addHeader(UserContextHeaders.USER_VALIDATED, "true");
		request.addHeader(UserContextHeaders.USER_ID, "7");
		request.addHeader(UserContextHeaders.USER_NAME, "alice");
		request.addHeader(UserContextHeaders.USER_ROLE, "admin,user");
		request.addHeader(UserContextHeaders.USER_PERMISSION, "order:create,order:read");
		request.addHeader(UserContextHeaders.USER_TENANT, "88");
		request.addHeader(UserContextHeaders.USER_DEPT_ID, "99");
		request.addHeader(UserContextHeaders.USER_STATUS, "ACTIVE");
		request.addHeader("X-Forwarded-For", "10.0.0.1, 10.0.0.2");
		request.addHeader("X-Client-Type", "web");
		request.addHeader("X-Device-Id", "device-1");
		CapturingChain chain = new CapturingChain(() -> {
			UserDetails current = SecurityContextHolder.current();
			assertThat(current.getValidated()).isTrue();
			assertThat(current.getId()).isEqualTo(7L);
			assertThat(current.getUsername()).isEqualTo("alice");
			assertThat(current.getRoles()).containsExactly("admin", "user");
			assertThat(current.getPermissions()).containsExactly("order:create", "order:read");
			assertThat(current.getTenant()).isEqualTo(88L);
			assertThat(current.getDeptId()).isEqualTo(99L);
			assertThat(current.getStatus()).isEqualTo(UserStatus.ACTIVE);
			assertThat(current.getClientIp()).isEqualTo("10.0.0.1");
			assertThat(current.getClientType()).isEqualTo("WEB");
			assertThat(current.getDeviceId()).isEqualTo("device-1");
		});

		filter.doFilter(request, new MockHttpServletResponse(), chain);

		assertThat(chain.called).isTrue();
	}

	@Test
	void missingGatewayHeadersShouldKeepAnonymousContext() throws Exception {

		CapturingChain chain = new CapturingChain(() ->
				assertThat(SecurityContextHolder.isAnonymous()).isTrue()
		);

		filter.doFilter(request(), new MockHttpServletResponse(), chain);

		assertThat(chain.called).isTrue();
	}

	@Test
	void invalidGatewayHeadersShouldWriteFailureResponse() throws Exception {

		MockHttpServletRequest request = request();
		request.addHeader(UserContextHeaders.USER_ID, "not-a-number");
		MockHttpServletResponse response = new MockHttpServletResponse();
		CapturingChain chain = new CapturingChain(() -> {
		});

		filter.doFilter(request, response, chain);

		assertThat(chain.called).isFalse();
		assertThat(response.getContentType()).isEqualTo("application/json;charset=UTF-8");
		assertThat(response.getContentAsString()).contains("invalid user header: x-user-id");
	}

	private MockHttpServletRequest request() {

		MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/demo");
		request.setRequestURI("/api/demo");
		request.setRemoteAddr("127.0.0.1");
		return request;
	}

	private static class CapturingChain implements FilterChain {

		private final CheckedRunnable assertion;

		private boolean called;

		private CapturingChain(CheckedRunnable assertion) {

			this.assertion = assertion;
		}

		@Override
		public void doFilter(ServletRequest request, ServletResponse response) throws IOException, ServletException {

			called = true;
			assertion.run();
		}
	}

	@FunctionalInterface
	private interface CheckedRunnable {

		void run() throws IOException, ServletException;
	}
}
