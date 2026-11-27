package com.rizwill.rizwill_apartelle.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.rizwill.rizwill_apartelle.Entity.AuditAction;
import com.rizwill.rizwill_apartelle.Entity.AuditEntityType;
import com.rizwill.rizwill_apartelle.Common.BusinessRuleException;
import com.rizwill.rizwill_apartelle.Common.NameNormalizer;
import com.rizwill.rizwill_apartelle.Common.PageResponse;
import com.rizwill.rizwill_apartelle.Common.ResourceNotFoundException;
import com.rizwill.rizwill_apartelle.Security.JwtService;
import com.rizwill.rizwill_apartelle.Dto.ChangePasswordRequest;
import com.rizwill.rizwill_apartelle.Dto.CreateUserRequest;
import com.rizwill.rizwill_apartelle.Dto.LoginResponse;
import com.rizwill.rizwill_apartelle.Dto.SetTempPasswordRequest;
import com.rizwill.rizwill_apartelle.Dto.UpdateAccountRequest;
import com.rizwill.rizwill_apartelle.Dto.UpdateUserRequest;
import com.rizwill.rizwill_apartelle.Dto.UserDto;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.rizwill.rizwill_apartelle.Entity.Role;
import com.rizwill.rizwill_apartelle.Entity.User;
import com.rizwill.rizwill_apartelle.Repository.UserRepository;

@Service
public class UserService {

	private final UserRepository userRepository;
	private final PasswordEncoder passwordEncoder;
	private final JwtService jwtService;
	private final AuditService auditService;

	public UserService(
			UserRepository userRepository,
			PasswordEncoder passwordEncoder,
			JwtService jwtService,
			AuditService auditService
	) {
		this.userRepository = userRepository;
		this.passwordEncoder = passwordEncoder;
		this.jwtService = jwtService;
		this.auditService = auditService;
	}

	@Transactional(readOnly = true)
	public PageResponse<UserDto> listUsers(String search, Role role, Boolean active, Pageable pageable) {
		Specification<User> spec = (root, query, cb) -> {
			List<Predicate> predicates = new ArrayList<>();
			if (role != null) {
				predicates.add(cb.equal(root.get("role"), role));
			}
			if (active != null) {
				predicates.add(cb.equal(root.get("active"), active));
			}
			if (search != null && !search.isBlank()) {
				String pattern = "%" + search.trim().toLowerCase(Locale.ROOT) + "%";
				predicates.add(cb.or(
						cb.like(cb.lower(root.get("fullName")), pattern),
						cb.like(cb.lower(root.get("email")), pattern)
				));
			}
			return cb.and(predicates.toArray(new Predicate[0]));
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
		caretaker.setMustChangePassword(true);

		User saved = userRepository.save(caretaker);
		auditService.record(
				actor,
				AuditAction.USER_CREATE,
				AuditEntityType.USER,
				saved.getId(),
				"Created Caretaker account for " + saved.getFullName() + " (" + saved.getEmail() + ")",
				null,
				userSnapshot(saved)
		);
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
		Map<String, Object> before = userSnapshot(target);
		target.setFullName(fullName);
		target.setEmail(email);
		User saved = userRepository.save(target);

		auditService.record(
				actor,
				AuditAction.USER_EDIT,
				AuditEntityType.USER,
				saved.getId(),
				"Updated account details for " + saved.getFullName() + " (" + saved.getEmail() + ")",
				before,
				userSnapshot(saved)
		);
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
		Map<String, Object> before = userSnapshot(target);
		target.setActive(false);
		target.incrementTokenVersion();
		User saved = userRepository.save(target);

		auditService.record(
				actor,
				AuditAction.USER_DISABLE,
				AuditEntityType.USER,
				saved.getId(),
				"Disabled Caretaker account " + saved.getFullName() + " (" + saved.getEmail() + ")",
				before,
				userSnapshot(saved)
		);
		return UserDto.from(saved);
	}

	@Transactional
	public UserDto enableUser(Long id, User actor) {
		User target = requireUser(id);
		if (target.isActive()) {
			throw BusinessRuleException.conflict("ALREADY_ACTIVE", "Account is already active.");
		}
		Map<String, Object> before = userSnapshot(target);
		target.setActive(true);
		target.setFailedLoginAttempts(0);
		target.setLockedUntil(null);
		User saved = userRepository.save(target);

		auditService.record(
				actor,
				AuditAction.USER_ENABLE,
				AuditEntityType.USER,
				saved.getId(),
				"Re-enabled Caretaker account " + saved.getFullName() + " (" + saved.getEmail() + ")",
				before,
				userSnapshot(saved)
		);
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

		Map<String, Object> before = userSnapshot(target);
		target.setPasswordHash(passwordEncoder.encode(request.temporaryPassword()));
		target.setMustChangePassword(true);
		target.setFailedLoginAttempts(0);
		target.setLockedUntil(null);
		target.incrementTokenVersion();
		User saved = userRepository.save(target);

		auditService.record(
				actor,
				AuditAction.USER_TEMP_PASSWORD,
				AuditEntityType.USER,
				saved.getId(),
				"Issued temporary password for " + saved.getFullName() + " (" + saved.getEmail() + ")",
				before,
				userSnapshot(saved)
		);
		return UserDto.from(saved);
	}

	@Transactional(readOnly = true)
	public UserDto getMyAccount(User currentUser) {
		return UserDto.from(requireUser(currentUser.getId()));
	}

	@Transactional
	public UserDto updateMyAccount(User currentUser, UpdateAccountRequest request) {
		User managed = requireUser(currentUser.getId());
		String fullName = validateFullName(request.fullName());
		String email = normalizeEmail(request.email());
		if (userRepository.existsByEmailIgnoreCaseAndIdNot(email, managed.getId())) {
			throw BusinessRuleException.conflict("DUPLICATE_EMAIL", "Another account already uses this email.");
		}
		Map<String, Object> before = userSnapshot(managed);
		managed.setFullName(fullName);
		managed.setEmail(email);
		User saved = userRepository.save(managed);

		auditService.record(
				saved,
				AuditAction.USER_EDIT,
				AuditEntityType.USER,
				saved.getId(),
				"Updated own account profile (" + saved.getEmail() + ")",
				before,
				userSnapshot(saved)
		);
		return UserDto.from(saved);
	}

	@Transactional
	public LoginResponse changeMyPassword(User currentUser, ChangePasswordRequest request) {
		User managed = requireUser(currentUser.getId());
		if (!passwordEncoder.matches(request.currentPassword(), managed.getPasswordHash())) {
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
		managed.setMustChangePassword(false);
		managed.incrementTokenVersion();
		User saved = userRepository.save(managed);

		String newToken = jwtService.generateToken(saved);
		return new LoginResponse(newToken, UserDto.from(saved));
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
		return userRepository.findById(id)
				.orElseThrow(() -> new ResourceNotFoundException("User", id));
	}

	private static Map<String, Object> userSnapshot(User user) {
		Map<String, Object> map = new LinkedHashMap<>();
		map.put("id", user.getId());
		map.put("fullName", user.getFullName());
		map.put("email", user.getEmail());
		map.put("role", user.getRole().name());
		map.put("active", user.isActive());
		map.put("mustChangePassword", user.isMustChangePassword());
		return map;
	}

	private static String normalizeEmail(String email) {
		return NameNormalizer.normalizeEmail(email);
	}
}
