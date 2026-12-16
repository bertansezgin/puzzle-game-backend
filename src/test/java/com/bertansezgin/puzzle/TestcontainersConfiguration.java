package com.bertansezgin.puzzle;

import java.time.Clock;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/** Real PostgreSQL and Redis in containers, and a clock the tests can move. */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

	/** Official images through the AWS public mirror, which has no Docker Hub pull limit. */
	static final String IMAGES = "public.ecr.aws/docker/library/";

	@Bean
	@ServiceConnection
	PostgreSQLContainer postgresContainer() {
		return new PostgreSQLContainer(DockerImageName.parse(IMAGES + "postgres:17-alpine").asCompatibleSubstituteFor("postgres"));
	}

	@Bean
	@ServiceConnection(name = "redis")
	GenericContainer<?> redisContainer() {
		return new GenericContainer<>(DockerImageName.parse(IMAGES + "redis:7-alpine")).withExposedPorts(6379);
	}

	@Bean
	@Primary
	MutableClock testClock() {
		return new MutableClock();
	}

	@Bean
	Clock clock(MutableClock clock) {
		return clock;
	}
}
