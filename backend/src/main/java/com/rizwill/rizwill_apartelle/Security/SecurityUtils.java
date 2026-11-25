package com.rizwill.rizwill_apartelle.Security;

import java.util.Optional;

import com.rizwill.rizwill_apartelle.Common.BusinessRuleException;
import com.rizwill.rizwill_apartelle.Entity.Role;
import com.rizwill.rizwill_apartelle.Entity.User;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

public final class SecurityUtils {

	private SecurityUtils() {
	}

	public static Optional<User> currentUserOptional() {
		Authentication auth = SecurityContextHolder.getContext().getAuthentication();
		if (auth == null || !auth.isAuthenticated()) {
			return Optional.empty();
		}
		Object principal = auth.getPrincipal();
		if (principal instanceof UserPrincipal userPrincipal) {
			return Optional.of(userPrincipal.getUser());
		}
		return Optional.empty();
	}

	public static User currentUser() {
		return currentUserOptional()
				.orElseThrow(() -> BusinessRuleException.unauthorized("UNAUTHORIZED", "Authentication is required."));
	}

	public static boolean isLandlord() {
		return currentUserOptional()
				.map(u -> u.getRole() == Role.LANDLORD)
				.orElse(false);
	}
}
