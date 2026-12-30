package io.eneros.edge.configstore.api;

import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The periods of a Time-of-Use schedule, in the local time of the site. The
 * configuration store checks a schedule with it, and the Time-of-Use Controller
 * runs it. See the Detailed Design Document, section 7.5.
 *
 * @param periods the periods, which never overlap
 */
public record Schedule(List<Period> periods) {

	/** What a period does with the battery. */
	public enum Action {
		/** Charges with at least the power, up to the state of charge. */
		CHARGE,
		/** Keeps the energy in the battery. */
		HOLD
	}

	/**
	 * A period of one or more days of the week.
	 *
	 * @param text   the period as it is written in the settings
	 * @param days   the days on which it starts
	 * @param from   its first minute of the day
	 * @param to     the minute of the day at which it ends. If it is not after the
	 *               first one, the period ends on the next day
	 * @param action what it does
	 * @param power  the power in W, or 0 to hold
	 * @param soc    the target state of charge in %, or 0 to hold
	 */
	public record Period(String text, Set<DayOfWeek> days, int from, int to, Action action, int power, int soc) {

		boolean isActive(DayOfWeek day, int minute) {
			if (this.from < this.to) {
				return this.days.contains(day) && minute >= this.from && minute < this.to;
			}
			return this.days.contains(day) && minute >= this.from
					|| this.days.contains(day.minus(1)) && minute < this.to;
		}
	}

	/** A schedule that cannot be used. The message never holds a value of the settings. */
	public static final class NotValidException extends Exception {
		private static final long serialVersionUID = 1L;

		private NotValidException(String message) {
			super(message);
		}
	}

	private static final int MINUTES_OF_DAY = 24 * 60;
	private static final List<String> DAYS = List.of("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN");
	private static final String DAY = "(" + String.join("|", DAYS) + ")";
	private static final String TIME = "(\\d\\d):([0-5]\\d)";
	private static final Pattern FORM = Pattern.compile(
			DAY + "(?:-" + DAY + ")? " + TIME + "-" + TIME + " (?:(HOLD)|CHARGE (\\d{1,9}) W (\\d{1,3}) %)");

	public Schedule {
		periods = List.copyOf(periods);
	}

	/**
	 * Reads a schedule, for example <code>MON-FRI 22:00-06:00 CHARGE 3000 W 80 %</code>
	 * and <code>MON-SUN 18:00-22:00 HOLD</code>.
	 *
	 * @param texts the periods. Empty ones are left out
	 * @return the schedule
	 * @throws NotValidException if a period is not valid, two overlap, or there is none
	 */
	public static Schedule read(List<String> texts) throws NotValidException {
		final var periods = new ArrayList<Period>();
		for (var text : texts) {
			if (!text.isBlank()) {
				periods.add(read(text.trim(), periods.size() + 1));
			}
		}
		if (periods.isEmpty()) {
			throw new NotValidException("holds no period");
		}
		for (var day : DayOfWeek.values()) {
			for (var minute = 0; minute < MINUTES_OF_DAY; minute++) {
				var first = 0;
				for (var i = 0; i < periods.size(); i++) {
					if (!periods.get(i).isActive(day, minute)) {
						continue;
					}
					if (first > 0) {
						throw new NotValidException("holds periods that overlap: number " + first + " and " + (i + 1));
					}
					first = i + 1;
				}
			}
		}
		return new Schedule(periods);
	}

	private static Period read(String text, int number) throws NotValidException {
		final var m = FORM.matcher(text);
		if (!m.matches()) {
			throw notValid(number);
		}
		final var from = minute(m.group(3), m.group(4));
		final var to = minute(m.group(5), m.group(6));
		if (from >= MINUTES_OF_DAY || to > MINUTES_OF_DAY || from == to) {
			throw notValid(number);
		}
		final var days = days(m.group(1), m.group(2) == null ? m.group(1) : m.group(2));
		if (m.group(7) != null) {
			return new Period(text, days, from, to, Action.HOLD, 0, 0);
		}
		final var power = Integer.parseInt(m.group(8));
		final var soc = Integer.parseInt(m.group(9));
		if (power < 1 || soc < 1 || soc > 100) {
			throw notValid(number);
		}
		return new Period(text, days, from, to, Action.CHARGE, power, soc);
	}

	private static NotValidException notValid(int number) {
		return new NotValidException("holds a period that is not valid: number " + number);
	}

	private static int minute(String hours, String minutes) {
		return Integer.parseInt(hours) * 60 + Integer.parseInt(minutes);
	}

	/** The days can pass the end of the week, such as SAT-MON. */
	private static Set<DayOfWeek> days(String first, String last) {
		final var end = DayOfWeek.of(DAYS.indexOf(last) + 1);
		final var result = EnumSet.of(end);
		for (var day = DayOfWeek.of(DAYS.indexOf(first) + 1); day != end; day = day.plus(1)) {
			result.add(day);
		}
		return result;
	}

	/**
	 * Gets the period that is active at a local time. A daylight saving change needs no
	 * rule of its own: a period in the skipped hour is never active, and one in the
	 * repeated hour is active twice.
	 *
	 * @param siteTime the local time of the site
	 * @return the period, or empty
	 */
	public Optional<Period> at(LocalDateTime siteTime) {
		final var minute = siteTime.getHour() * 60 + siteTime.getMinute();
		return this.periods.stream().filter(p -> p.isActive(siteTime.getDayOfWeek(), minute)).findFirst();
	}
}
