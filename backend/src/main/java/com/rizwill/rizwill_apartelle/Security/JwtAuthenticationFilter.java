package com.rizwill.rizwill_apartelle.Security;

import java.io.IOException;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.Optional;

import com.rizwill.rizwill_apartelle.Common.ErrorResponse;
import com.rizwill.rizwill_apartelle.Entity.User;
import com.rizwill.rizwill_apartelle.Repository.UserRepository;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

	private static final String BEARER_PREFIX = "Bearer ";

	private final JwtService jwtService;
	private final UserRepository userRepository;
	private final ObjectMapper objectMapper;
	private final Clock clock;

	public JwtAuthenticationFilter(
			JwtService jwtService,
			UserRepository userRepository,
			ObjectMapper objectMapper,
			Clock clock
	) {
		this.jwtService = jwtService;
		this.userRepository = userRepository;
		this.objectMapper = objectMapper;
		this.clock = clock;
	}

	@Override
	protected void doFilterInternal(
			HttpServletRequest request,
			HttpServletResponse response,
			FilterChain filterChain
	) throws ServletException, IOException {
		String authHeader = request.getHeader(HttpHeaders.AUTHORIZATION);
		if (authHeader == null || !authHeader.startsWith(BEARER_PREFIX)) {
			filterChain.doFilter(request, response);
			return;
		}

		String token = authHeader.substring(BEARER_PREFIX.length()).trim();
		if (token.isEmpty()) {
			writeUnauthorized(response, "INVALID_TOKEN", "Invalid authentication token.");
			return;
		}

		Claims claims;
		Long userId;
		long tokenVersion;
		try {
			claims = jwtService.parseClaims(token);
			userId = jwtService.extractUserId(claims);
			tokenVersion = jwtService.extractTokenVersion(claims);
		} catch (JwtException | IllegalArgumentException ex) {
			writeUnauthorized(response, "INVALID_TOKEN", "Session expired or invalid. Please log in again.");
			return;
		}

		Optional<User> userOpt = userRepository.findById(userId);
		if (userOpt.isEmpty()) {
			writeUnauthorized(response, "UNAUTHORIZED", "User account no longer exists.");
			return;
		}

		User user = userOpt.get();
		if (!user.isActive()) {
			writeUnauthorized(response, "ACCOUNT_DISABLED", "Your account has been disabled. Contact the Landlord.");
			return;
		}
		if (user.getTokenVersion() != tokenVersion) {
			writeUnauthorized(response, "TOKEN_REVOKED", "Your session has ended. Please log in again.");
			return;
		}

		UserPrincipal principal = new UserPrincipal(user);
		UsernamePasswordAuthenticationToken authentication =
				new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities());
		authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
		SecurityContextHolder.getContext().setAuthentication(authentication);

		filterChain.doFilter(request, response);
	}

	private void writeUnauthorized(HttpServletResponse response, String code, String message) throws IOException {
		SecurityContextHolder.clearContext();
		response.setStatus(HttpStatus.UNAUTHORIZED.value());
		response.setContentType(MediaType.APPLICATION_JSON_VALUE);
		ErrorResponse body = new ErrorResponse(
				HttpStatus.UNAUTHORIZED.value(),
				code,
				message,
				Map.of(),
				Map.of(),
				OffsetDateTime.now(clock)
		);
		objectMapper.writeValue(response.getWriter(), body);
	}
}
