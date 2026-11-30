package com.rizwill.rizwill_apartelle.Seed;

import java.util.Locale;

import com.rizwill.rizwill_apartelle.Security.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import com.rizwill.rizwill_apartelle.Entity.Role;
import com.rizwill.rizwill_apartelle.Entity.User;
import com.rizwill.rizwill_apartelle.Repository.UserRepository;

@Component
@Order(1)
public class LandlordBootstrap implements ApplicationRunner {

	private static final Logger log = LoggerFactory.getLogger(LandlordBootstrap.class);

	private final UserRepository userRepository;
	private final PasswordEncoder passwordEncoder;
	private final AppProperties appProperties;

	public LandlordBootstrap(
			UserRepository userRepository,
			PasswordEncoder passwordEncoder,
			AppProperties appProperties
	) {
		this.userRepository = userRepository;
		this.passwordEncoder = passwordEncoder;
		this.appProperties = appProperties;
	}

	@Override
	@Transactional
	public void run(ApplicationArguments args) {
		if (userRepository.existsByRole(Role.LANDLORD)) {
			return;
		}
		AppProperties.Landlord cfg = appProperties.getLandlord();
		if (cfg.getEmail() == null || cfg.getEmail().isBlank()
				|| cfg.getPassword() == null || cfg.getPassword().isBlank()) {
			log.warn("Skipping initial Landlord bootstrap because app.landlord.email or app.landlord.password is blank.");
			return;
		}
		User landlord = new User();
		landlord.setFullName((cfg.getName() != null && !cfg.getName().isBlank()) ? cfg.getName().trim() : "Landlord");
		landlord.setEmail(cfg.getEmail().trim().toLowerCase(Locale.ROOT));
		landlord.setPasswordHash(passwordEncoder.encode(cfg.getPassword()));
		landlord.setRole(Role.LANDLORD);
		landlord.setActive(true);
		landlord.setMustChangePassword(cfg.isMustChangePassword());
		userRepository.save(landlord);
		log.info("Bootstrapped initial Landlord account for {}", landlord.getEmail());
	}
}
