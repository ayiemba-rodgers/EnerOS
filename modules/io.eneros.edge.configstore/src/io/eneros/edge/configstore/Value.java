package io.eneros.edge.configstore;

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonPrimitive;

import io.openems.common.exceptions.OpenemsException;

/**
 * Writes the value of a setting as JSON and reads it back with the same Java
 * type. JSON alone does not tell, for example, an int from a long.
 */
final class Value {

	private record Kind(Class<?> type, Function<String, Object> parse) {
	}

	private static final Map<String, Kind> KINDS = Map.ofEntries(//
			kind(String.class, s -> s), kind(Boolean.class, Value::parseBoolean), kind(boolean.class, Value::parseBoolean),
			kind(Integer.class, Integer::valueOf), kind(int.class, Integer::valueOf), //
			kind(Long.class, Long::valueOf), kind(long.class, Long::valueOf), //
			kind(Double.class, Double::valueOf), kind(double.class, Double::valueOf), //
			kind(Float.class, Float::valueOf), kind(float.class, Float::valueOf), //
			kind(Short.class, Short::valueOf), kind(short.class, Short::valueOf), //
			kind(Byte.class, Byte::valueOf), kind(byte.class, Byte::valueOf), //
			kind(Character.class, Value::parseCharacter), kind(char.class, Value::parseCharacter));

	private Value() {
	}

	private static Map.Entry<String, Kind> kind(Class<?> type, Function<String, Object> parse) {
		return Map.entry(type.getSimpleName(), new Kind(type, parse));
	}

	private static Object parseBoolean(String text) {
		if (!text.equals("true") && !text.equals("false")) {
			throw new IllegalArgumentException("not a boolean");
		}
		return text.equals("true");
	}

	private static Object parseCharacter(String text) {
		if (text.length() != 1) {
			throw new IllegalArgumentException("not a character");
		}
		return text.charAt(0);
	}

	static JsonElement toJson(Object value) {
		return switch (value) {
		case null -> JsonNull.INSTANCE;
		case Collection<?> c -> toJson(c.toArray());
		case Boolean b -> new JsonPrimitive(b);
		case Double d when d.isNaN() || d.isInfinite() -> new JsonPrimitive(d.toString()); // not possible in JSON
		case Float f when f.isNaN() || f.isInfinite() -> new JsonPrimitive(f.toString());
		case Number n -> new JsonPrimitive(n);
		default -> {
			if (!value.getClass().isArray()) {
				yield new JsonPrimitive(value.toString());
			}
			final var result = new JsonArray();
			for (var i = 0; i < Array.getLength(value); i++) {
				result.add(toJson(Array.get(value, i)));
			}
			yield result;
		}
		};
	}

	/** Returns the Java type, or null if {@link #read} finds it without help. */
	static String typeOf(Object value) {
		final var type = value instanceof Collection<?> c ? (c.isEmpty() ? "String" : name(c.iterator().next())) + "[]"
				: name(value);
		return switch (type) {
		case "String", "Boolean", "Integer", "String[]" -> null;
		default -> type;
		};
	}

	private static String name(Object value) {
		return value instanceof Object[] all && value.getClass() == Object[].class
				? (all.length == 0 ? "String" : name(all[0])) + "[]"
				: value.getClass().getSimpleName();
	}

	/**
	 * Reads a value.
	 *
	 * @param json the JSON
	 * @param type the Java type, or null for a type that JSON can tell
	 * @return the value
	 * @throws OpenemsException if they do not fit together. The message never holds
	 *                          the value
	 */
	static Object read(JsonElement json, String type) throws OpenemsException {
		try {
			if (json.isJsonArray()) {
				final var kind = type == null ? KINDS.get("String")
						: type.endsWith("[]") ? KINDS.get(type.substring(0, type.length() - 2)) : null;
				final var result = Array.newInstance(kind.type, json.getAsJsonArray().size());
				for (var i = 0; i < json.getAsJsonArray().size(); i++) {
					Array.set(result, i, kind.parse.apply(json.getAsJsonArray().get(i).getAsString()));
				}
				return result;
			}
			final var value = json.getAsJsonPrimitive();
			if (type == null && value.isBoolean()) {
				return value.getAsBoolean();
			}
			return KINDS.get(type != null ? type : value.isNumber() ? "Integer" : "String").parse
					.apply(value.getAsString());
		} catch (RuntimeException e) {
			throw new OpenemsException("A value does not have the type " + (type == null ? "that is expected" : type));
		}
	}

	/** Returns each text in a value, also of numbers. */
	static List<String> texts(Object value) {
		final var result = new ArrayList<String>();
		if (value instanceof Collection<?> c) {
			c.forEach(v -> result.addAll(texts(v)));
		} else if (value != null && value.getClass().isArray()) {
			for (var i = 0; i < Array.getLength(value); i++) {
				result.addAll(texts(Array.get(value, i)));
			}
		} else if (value != null && !(value instanceof Boolean)) {
			result.add(value.toString());
		}
		return result;
	}

	static boolean isEmpty(Object value) {
		return !(value instanceof Boolean) && texts(value).stream().allMatch(String::isEmpty);
	}
}
