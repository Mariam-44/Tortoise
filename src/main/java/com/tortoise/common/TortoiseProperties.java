package com.tortoise.common;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Business settings from {@code application.properties} ({@code tortoise.*}).
 *
 * @param paymentWindow how long a winner (or a promoted waitlister) has to confirm their seat
 */
@ConfigurationProperties("tortoise")
public record TortoiseProperties(Duration paymentWindow) {
}
