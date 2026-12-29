package io.eneros.edge.limits;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

/** A Channel address. A text that is none gets an address that no Channel has. */
record Address(String component, String channel) {

	static Address of(String text) {
		final var parts = text.strip().split("/", -1);
		return parts.length == 2 ? new Address(parts[0], parts[1]) : new Address(text.strip(), "");
	}

	static Set<Address> of(String[] texts) {
		return Arrays.stream(texts).filter(t -> !t.isBlank()).map(Address::of).collect(Collectors.toUnmodifiableSet());
	}

	@Override
	public String toString() {
		return this.component + "/" + this.channel;
	}
}
