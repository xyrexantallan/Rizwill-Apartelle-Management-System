package com.rizwill.rizwill_apartelle;

import java.time.Clock;
import java.time.ZoneId;
import java.util.TimeZone;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
public class RizwillApartelleApplication {

	public static final ZoneId MANILA_ZONE = ZoneId.of("Asia/Manila");

	static {
		TimeZone.setDefault(TimeZone.getTimeZone(MANILA_ZONE));
	}

	public static void main(String[] args) {
		TimeZone.setDefault(TimeZone.getTimeZone(MANILA_ZONE));
		SpringApplication.run(RizwillApartelleApplication.class, args);
	}

	@Bean
	public Clock clock() {
		return Clock.system(MANILA_ZONE);
	}
}
