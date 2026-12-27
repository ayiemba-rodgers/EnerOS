package io.eneros.backend.edgegate;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

class HeaderTest {

	private static Optional<String> key(String lines) {
		return Header.parse("GET / HTTP/1.1\r\n" + lines + "\r\n\r\n").key();
	}

	@Test
	void findsTheKey() {
		for (var line : List.of("apikey: abc", "APIKEY:abc", "ApiKey \t:  abc  ", "Host: x\r\napikey: abc\r\nA: b")) {
			assertEquals(Optional.of("abc"), key(line), line);
		}
	}

	@Test
	void refusesAMissingOrUnclearKey() {
		for (var line : List.of("Host: x", "apikey:", "apikey:  ", "apikey", "x-apikey: abc", //
				"apikey: abc\r\napikey: abc", "apikey: abc\r\nAPIKEY : def", "apikey: abc\r\n def", //
				"apikey: abc\r\n\tdef", "A: b\napikey: abc", "A: b\rapikey: abc\r\napikey: abc")) {
			assertEquals(Optional.empty(), key(line), line);
		}
	}

	@Test
	void replacesOnlyTheKey() {
		final var header = Header.parse("GET /a?b HTTP/1.1\r\nHost: x\r\nApiKey : real\r\nC:  d \r\n\r\n");
		assertEquals("GET /a?b HTTP/1.1\r\nHost: x\r\napikey: internal\r\nC:  d \r\n\r\n",
				new String(header.withKey("internal"), ISO_8859_1));
	}
}
