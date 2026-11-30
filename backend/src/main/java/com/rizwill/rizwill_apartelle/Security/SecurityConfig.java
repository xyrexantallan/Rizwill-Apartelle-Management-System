package com.rizwill.rizwill_apartelle.Security;

import java.io.IOException;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.rizwill.rizwill_apartelle.Common.ErrorResponse;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import tools.jackson.databind.ObjectMapper;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

	private final JwtAuthenticationFilter jwtAuthenticationFilter;
	private final AppProperties appProperties;
	private final ObjectMapper objectMapper;
	private final Clock clock;

	public SecurityConfig(
			JwtAuthenticationFilter jwtAuthenticationFilter,
			AppProperties appProperties,
			ObjectMapper objectMapper,
			Clock clock
	) {
		this.jwtAuthenticationFilter = jwtAuthenticationFilter;
		this.appProperties = appProperties;
		this.objectMapper = objectMapper;
		this.clock = clock;
	}

	@Bean
	public PasswordEncoder passwordEncoder() {
		return new BCryptPasswordEncoder();
	}

	@Bean
	public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
		http
				.csrf(AbstractHttpConfigurer::disable)
				.cors(Customizer.withDefaults())
				.headers(headers -> headers
						.contentTypeOptions(Customizer.withDefaults())
						.frameOptions(frame -> frame.deny())
						.referrerPolicy(referrer -> referrer
								.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN))
						.permissionsPolicyHeader(permissions -> permissions
								.policy("camera=(), microphone=(), geolocation=(), payment=()"))
				)
				.sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
				.authorizeHttpRequests(auth -> auth
						.requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
						.requestMatchers(
								"/api/auth/login",
								"/api/auth/forgot-password",
								"/api/auth/reset-password",
								"/api/auth/validate-reset-token",
								"/error"
						).permitAll()
						.requestMatchers("/actuator/health", "/actuator/health/**").authenticated()
						.requestMatchers("/actuator/**").hasRole("LANDLORD")
						.anyRequest().authenticated()
				)
				.exceptionHandling(ex -> ex
						.authenticationEntryPoint((request, response, authException) ->
								writeJsonError(response, HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Authentication is required."))
						.accessDeniedHandler((request, response, accessDeniedException) ->
								writeJsonError(response, HttpStatus.FORBIDDEN, "FORBIDDEN", "You do not have permission to perform this action."))
				)
				.addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

		return http.build();
	}

	@Bean
	public CorsConfigurationSource corsConfigurationSource() {
		CorsConfiguration config = new CorsConfiguration();
		List<String> origins = new ArrayList<>();
		String configured = appProperties.getFrontend().getUrl();
		if (configured != null && !configured.isBlank()) {
			for (String origin : configured.split(",")) {
				String trimmed = origin.trim();
				if (!trimmed.isEmpty()) {
					origins.add(trimmed);
				}
			}
		}
		if (appProperties.getCors().isAllowLocalhost()) {
			// Vite moves to 5174, 5175... when 5173 is busy, so allow local dev ports only when opted in.
			origins.add("http://localhost:[*]");
			origins.add("http://127.0.0.1:[*]");
		}
		config.setAllowedOriginPatterns(origins);
		config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
		config.setAllowedHeaders(List.of("*"));
		config.setExposedHeaders(List.of("Authorization", "Content-Disposition"));
		config.setAllowCredentials(true);
		config.setMaxAge(3600L);

		UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
		source.registerCorsConfiguration("/**", config);
		return source;
	}

	private void writeJsonError(
			HttpServletResponse response,
			HttpStatus status,
			String code,
			String message
	) throws IOException {
		response.setStatus(status.value());
		response.setContentType(MediaType.APPLICATION_JSON_VALUE);
		ErrorResponse body = new ErrorResponse(
				status.value(),
				code,
				message,
				Map.of(),
				Map.of(),
				OffsetDateTime.now(clock)
		);
		objectMapper.writeValue(response.getWriter(), body);
	}
}
