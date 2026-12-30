package io.eneros.edge.configstore;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import org.junit.jupiter.api.Test;

import io.eneros.edge.configstore.api.Schedule;
import io.eneros.edge.configstore.api.Schedule.Action;
import io.eneros.edge.configstore.api.Schedule.NotValidException;
import io.eneros.edge.configstore.api.Schedule.Period;

class ScheduleTest {

	private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");

	/** Returns the number of the active period, or 0. 2027-01-04 is a Monday. */
	private static int at(Schedule schedule, String siteTime) {
		return schedule.at(LocalDateTime.parse(siteTime)).map(p -> schedule.periods().indexOf(p) + 1).orElse(0);
	}

	private static boolean isActive(Schedule schedule, String utc) {
		return schedule.at(LocalDateTime.ofInstant(Instant.parse(utc), BERLIN)).isPresent();
	}

	private static void assertFault(String expected, String... periods) {
		assertEquals(expected,
				assertThrows(NotValidException.class, () -> Schedule.read(List.of(periods))).getMessage());
	}

	@Test
	void readsAPeriod() throws Exception {
		final var schedule = Schedule.read(List.of(" MON-FRI 22:00-06:00 CHARGE 3000 W 80 % ", "", "SUN 18:00-24:00 HOLD"));
		final Period charge = schedule.periods().get(0);
		assertEquals(Action.CHARGE, charge.action());
		assertEquals(3000, charge.power());
		assertEquals(80, charge.soc());
		assertEquals(5, charge.days().size());
		assertEquals("MON-FRI 22:00-06:00 CHARGE 3000 W 80 %", charge.text());
		assertEquals(Action.HOLD, schedule.periods().get(1).action());
	}

	@Test
	void theStartIsPartOfAPeriodAndTheEndIsNot() throws Exception {
		final var schedule = Schedule.read(List.of("MON 10:00-12:00 HOLD", "MON 12:00-24:00 HOLD"));
		assertEquals(0, at(schedule, "2027-01-04T09:59:59"));
		assertEquals(1, at(schedule, "2027-01-04T10:00:00"));
		assertEquals(1, at(schedule, "2027-01-04T11:59:59"));
		assertEquals(2, at(schedule, "2027-01-04T12:00:00"));
		assertEquals(2, at(schedule, "2027-01-04T23:59:59"));
		assertEquals(0, at(schedule, "2027-01-05T00:00:00"));
	}

	@Test
	void aPeriodCanPassMidnightAndTheEndOfTheWeek() throws Exception {
		final var schedule = Schedule.read(List.of("SUN 22:00-06:00 HOLD"));
		assertEquals(0, at(schedule, "2027-01-10T05:00:00"));
		assertEquals(1, at(schedule, "2027-01-10T22:00:00"));
		assertEquals(1, at(schedule, "2027-01-11T05:59:00"));
		assertEquals(0, at(schedule, "2027-01-11T06:00:00"));
		final var weekend = Schedule.read(List.of("SAT-MON 10:00-11:00 HOLD"));
		assertEquals(1, at(weekend, "2027-01-04T10:00:00"));
		assertEquals(0, at(weekend, "2027-01-05T10:00:00"));
		assertEquals(1, at(weekend, "2027-01-09T10:00:00"));
	}

	@Test
	void followsADaylightSavingChange() throws Exception {
		final var night = Schedule.read(List.of("MON-SUN 22:00-06:00 HOLD"));
		// 06:00 is 04:00 UTC after the change in spring, and 05:00 UTC after the one in autumn
		assertEquals(true, isActive(night, "2027-03-28T03:59:00Z"));
		assertEquals(false, isActive(night, "2027-03-28T04:00:00Z"));
		assertEquals(true, isActive(night, "2027-10-31T04:59:00Z"));
		assertEquals(false, isActive(night, "2027-10-31T05:00:00Z"));
		final var early = Schedule.read(List.of("MON-SUN 02:00-02:30 HOLD"));
		for (var minute = 0; minute < 60; minute++) { // the hour is skipped
			assertEquals(false, isActive(early, "2027-03-28T01:%02d:00Z".formatted(minute)));
		}
		assertEquals(true, isActive(early, "2027-10-31T00:10:00Z")); // the hour comes twice
		assertEquals(false, isActive(early, "2027-10-31T00:40:00Z"));
		assertEquals(true, isActive(early, "2027-10-31T01:10:00Z"));
	}

	@Test
	void refusesWhatIsNotValid() {
		for (var text : List.of("nonsense", "MON 10:00-11:00", "XYZ 10:00-11:00 HOLD", "MON 24:00-02:00 HOLD",
				"MON 10:60-11:00 HOLD", "MON 10:00-25:00 HOLD", "MON 10:00-24:30 HOLD", "MON 10:00-10:00 HOLD",
				"MON 10:00-11:00 CHARGE", "MON 10:00-11:00 CHARGE 0 W 80 %", "MON 10:00-11:00 CHARGE 3000 W 101 %",
				"MON 10:00-11:00 CHARGE 3000 W 0 %", "MON 10:00-11:00 CHARGE 9999999999 W 80 %",
				"MON 10:00-11:00 DISCHARGE 3000 W 20 %", "mon 10:00-11:00 HOLD")) {
			assertFault("holds a period that is not valid: number 2", "TUE 10:00-11:00 HOLD", text);
		}
		assertFault("holds no period");
		assertFault("holds no period", "");
	}

	@Test
	void refusesPeriodsThatOverlap() {
		assertFault("holds periods that overlap: number 1 and 2", "MON 22:00-06:00 HOLD", "TUE 05:59-07:00 HOLD");
		assertFault("holds periods that overlap: number 1 and 3", "SUN 23:00-01:00 HOLD", "WED 10:00-11:00 HOLD",
				"MON 00:30-02:00 HOLD");
	}
}
