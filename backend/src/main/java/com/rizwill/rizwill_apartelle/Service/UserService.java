package com.rizwill.rizwill_apartelle.Service;

import java.util.ArrayList;
import java.util.List;

import com.rizwill.rizwill_apartelle.Common.BusinessRuleException;
import com.rizwill.rizwill_apartelle.Common.NameNormalizer;
import com.rizwill.rizwill_apartelle.Common.PageResponse;
import com.rizwill.rizwill_apartelle.Common.ResourceNotFoundException;
import com.rizwill.rizwill_apartelle.Common.SpecUtils;
import com.rizwill.rizwill_apartelle.Dto.ChangePasswordRequest;
import com.rizwill.rizwill_apartelle.Dto.CreateUserRequest;
import com.rizwill.rizwill_apartelle.Dto.LoginResponse;
import com.rizwill.rizwill_apartelle.Dto.SetTempPasswordRequest;
import com.rizwill.rizwill_apartelle.Dto.UpdateAccountRequest;
import com.rizwill.rizwill_apartelle.Dto.UpdateUserRequest;
import com.rizwill.rizwill_apartelle.Dto.UserDto;
import com.rizwill.rizwill_apartelle.Entity.User;
import com.rizwill.rizwill_apartelle.Enum.Role;
import com.rizwill.rizwill_apartelle.Repository.UserRepository;
import com.rizwill.rizwill_apartelle.Security.JwtService;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {

	private final UserRepository userRepository;
	private final PasswordEncoder passwordEncoder;
	private final JwtService jwtService;

	public UserService(
			UserRepository userRepository,
			PasswordEncoder passwordEncoder,
			JwtService jwtService
	) {
		this.userRepository = userRepository;
		this.passwordEncoder = passwordEncoder;
		this.jwtService = jwtService;
	}

	@Transactional(readOnly = true)
	public PageResponse<UserDto> listUsers(String search, Role role, Boolean active, Pageable pageable) {
		Specification<User> spec = (root, query, cb) -> {
			List<Predicate> predicates = new ArrayList<>();
			SpecUtils.addEqualIfPresent(predicates, cb, root.get("role"), role);
			SpecUtils.addEqualIfPresent(predicates, cb, root.get("active"), active);
			SpecUtils.addLikeAny(predicates, cb, search, root.get("fullName"), root.get("email"));
			return SpecUtils.toPredicate(cb, predicates);
		};
		Page<User> page = userRepository.findAll(spec, pageable);
		return PageResponse.from(page, UserDto::from);
	}

	@Transactional(readOnly = true)
	public UserDto getUser(Long id) {
		User user = requireUser(id);
		return UserDto.from(user);
	}

	@Transactional
	public UserDto createCaretaker(CreateUserRequest request, User actor) {
		String fullName = validateFullName(request.fullName());
		String email = normalizeEmail(request.email());
		if (userRepository.existsByEmailIgnoreCase(email)) {
			throw BusinessRuleException.conflict("DUPLICATE_EMAIL", "An account with this email already exists.");
		}
		PasswordValidator.validate(request.temporaryPassword());

		User caretaker = new User();
		caretaker.setFullName(fullName);
		caretaker.setEmail(email);
		caretaker.setPasswordHash(passwordEncoder.encode(request.temporaryPassword()));
		caretaker.setRole(Role.CARETAKER);
		caretaker.setActive(true);

		User saved = userRepository.save(caretaker);
		return UserDto.from(saved);
	}

	@Transactional
	public UserDto updateUser(Long id, UpdateUserRequest request, User actor) {
		User target = requireUser(id);
		String fullName = validateFullName(request.fullName());
		String email = normalizeEmail(request.email());
		if (userRepository.existsByEmailIgnoreCaseAndIdNot(email, target.getId())) {
			throw BusinessRuleException.conflict("DUPLICATE_EMAIL", "Another account already uses this email.");
		}
		target.setFullName(fullName);
		target.setEmail(email);
		User saved = userRepository.save(target);
		return UserDto.from(saved);
	}

	@Transactional
	public UserDto disableUser(Long id, User actor) {
		User target = requireUser(id);
		if (target.getRole() == Role.LANDLORD) {
			throw BusinessRuleException.unprocessable(
					"CANNOT_DISABLE_LANDLORD",
					"The Landlord account cannot be disabled."
			);
		}
		if (!target.isActive()) {
			throw BusinessRuleException.conflict("ALREADY_DISABLED", "Account is already disabled.");
		}
		target.setActive(false);
		User saved = userRepository.save(target);
		return UserDto.from(saved);
	}

	@Transactional
	public UserDto enableUser(Long id, User actor) {
		User target = requireUser(id);
		if (target.isActive()) {
			throw BusinessRuleException.conflict("ALREADY_ACTIVE", "Account is already active.");
		}
		target.setActive(true);
		User saved = userRepository.save(target);
		return UserDto.from(saved);
	}

	@Transactional
	public UserDto setTemporaryPassword(Long id, SetTempPasswordRequest request, User actor) {
		User target = requireUser(id);
		if (target.getRole() == Role.LANDLORD) {
			throw BusinessRuleException.unprocessable(
					"CANNOT_SET_LANDLORD_TEMP_PASSWORD",
					"Cannot issue a temporary password for the Landlord account. Use My Account or Forgot Password instead."
			);
		}
		if (!target.isActive()) {
			throw BusinessRuleException.unprocessable(
					"ACCOUNT_DISABLED",
					"Cannot issue a temporary password for a disabled account. Re-enable the account first."
			);
		}
		PasswordValidator.validate(request.temporaryPassword());

		target.setPasswordHash(passwordEncoder.encode(request.temporaryPassword()));
		User saved = userRepository.save(target);
		return UserDto.from(saved);
	}

	@Transactional(readOnly = true)
	public UserDto getMyAccount(User currentUser) {
		return UserDto.from(requireUser(currentUser.getId()));
	}

	@Transactional
	public LoginResponse updateMyAccount(User currentUser, UpdateAccountRequest request) {
		User managed = requireUser(currentUser.getId());
		String fullName = validateFullName(request.fullName());
		String email = normalizeEmail(request.email());
		boolean emailChanged = !email.equals(managed.getEmail());

		if (emailChanged) {
			if (request.currentPassword() == null || request.currentPassword().isBlank()) {
				throw BusinessRuleException.unprocessable(
						"CURRENT_PASSWORD_REQUIRED",
						"Current password is required when changing your email address."
				);
			}
			if (PasswordValidator.exceedsMaxBytes(request.currentPassword())
					|| !passwordEncoder.matches(request.currentPassword(), managed.getPasswordHash())) {
				throw BusinessRuleException.unprocessable(
						"INVALID_CURRENT_PASSWORD",
						"Current password is incorrect."
				);
			}
		}

		if (userRepository.existsByEmailIgnoreCaseAndIdNot(email, managed.getId())) {
			throw BusinessRuleException.conflict("DUPLICATE_EMAIL", "Another account already uses this email.");
		}

		managed.setFullName(fullName);
		managed.setEmail(email);
		User saved = userRepository.save(managed);

		JwtService.TokenResult issued = jwtService.issueToken(saved);
		return new LoginResponse(issued.token(), issued.expiresAt(), UserDto.from(saved));
	}

	@Transactional
	public LoginResponse changeMyPassword(User currentUser, ChangePasswordRequest request) {
		User managed = requireUser(currentUser.getId());
		if (PasswordValidator.exceedsMaxBytes(request.currentPassword())
				|| !passwordEncoder.matches(request.currentPassword(), managed.getPasswordHash())) {
			throw BusinessRuleException.unprocessable(
					"INVALID_CURRENT_PASSWORD",
					"Current password is incorrect."
			);
		}
		PasswordValidator.validate(request.newPassword());
		if (passwordEncoder.matches(request.newPassword(), managed.getPasswordHash())) {
			throw BusinessRuleException.unprocessable(
					"SAME_AS_CURRENT_PASSWORD",
					"New password must be different from your current password."
			);
		}

		managed.setPasswordHash(passwordEncoder.encode(request.newPassword()));
		User saved = userRepository.save(managed);

		JwtService.TokenResult issued = jwtService.issueToken(saved);
		return new LoginResponse(issued.token(), issued.expiresAt(), UserDto.from(saved));
	}

	private static String validateFullName(String rawName) {
		String normalized = NameNormalizer.normalizeWhitespace(rawName);
		if (normalized.length() < 2 || normalized.length() > 150
				|| !NameNormalizer.hasValidPersonNameCharacters(normalized)) {
			throw BusinessRuleException.unprocessable(
					"INVALID_USER_NAME",
					"Full name must be at least 2 characters and contain only letters, spaces, hyphens, apostrophes, periods, or commas."
			);
		}
		return normalized;
	}

	private User requireUser(Long id) {
		return ResourceNotFoundException.requireFound(userRepository.findById(id), "User", id);
	}

	private static String normalizeEmail(String email) {
		return NameNormalizer.normalizeEmail(email);
	}
}
