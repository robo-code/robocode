/*
 * Copyright (c) 2001-2026 Mathew A. Nelson and Robocode contributors
 * All rights reserved. This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License v1.0
 * which accompanies this distribution, and is available at
 * https://robocode.sourceforge.io/license/epl-v10.html
 */
package tested.robots;


import robocode.AdvancedRobot;
import robocode.SkippedTurnEvent;

import java.util.ArrayList;
import java.util.List;


/**
 * Takes too long in some turns, and checks that it gets the right SkippedTurnEvents.
 * <p>
 * The tests run with a CPU constant of about 10 ms, so the battle waits about 10 ms for the robot in each turn.
 * In the turns from {@link #FIRST_LATE_TURN} to {@link #LAST_LATE_TURN}, the robot takes 30 ms, and the test holds the
 * battle at the end of the turn, so the robot is asleep before its commands are loaded. The robot must not skip these
 * turns. In turn {@link #SLOW_TURN}, the robot takes 60 ms, so it misses the next wake-ups and must skip exactly the
 * turns it was not woken for.
 *
 * @author Julian Kent (original)
 * @author Flemming N. Larsen (contributor)
 */
public class SkipTurnsLate extends AdvancedRobot {
	public static final int FIRST_LATE_TURN = 10;
	public static final int LAST_LATE_TURN = 12;
	public static final int SLOW_TURN = 30;
	private static final int LAST_TURN = 40;

	private final List<Long> skippedTurns = new ArrayList<Long>();

	@Override
	public void run() {
		long time = getTime();

		while (time < LAST_TURN) {
			if (time >= FIRST_LATE_TURN && time <= LAST_LATE_TURN) {
				busyWait(30);
			} else if (time == SLOW_TURN) {
				busyWait(60);
			}
			execute();
			final long nextTime = getTime();

			check(time, nextTime);
			skippedTurns.clear();
			time = nextTime;
		}

		// noinspection InfiniteLoopStatement
		for (;;) {
			doNothing();
		}
	}

	private void check(long time, long nextTime) {
		if (time >= FIRST_LATE_TURN && time <= LAST_LATE_TURN) {
			if (nextTime == time + 1 && skippedTurns.isEmpty()) {
				out.println("On time after late turn " + time);
			} else {
				wrong(time, nextTime);
			}
		} else if (time == SLOW_TURN) {
			if (nextTime > time + 1 && skippedTurns.equals(turns(time + 1, nextTime))) {
				out.println("Missed wake-up, skipped turns " + skippedTurns);
			} else {
				wrong(time, nextTime);
			}
		} else if (!skippedTurns.isEmpty()) {
			// The robot may also be late in other turns on a busy machine. Then the skipped turns must still be right:
			// either the late turn, when the robot is woken for the next turn, or the turns it was not woken for.
			boolean lateTurn = nextTime == time + 1 && skippedTurns.size() == 1 && skippedTurns.get(0) == time;

			if (!lateTurn && !skippedTurns.equals(turns(time + 1, nextTime))) {
				wrong(time, nextTime);
			}
		}
	}

	private void wrong(long time, long nextTime) {
		out.println("Wrong skipped turns " + skippedTurns + " when woken at " + time + " and " + nextTime);
	}

	@Override
	public void onSkippedTurn(SkippedTurnEvent event) {
		skippedTurns.add(event.getSkippedTurn());
	}

	private static List<Long> turns(long from, long to) {
		final List<Long> turns = new ArrayList<Long>();

		for (long turn = from; turn < to; turn++) {
			turns.add(turn);
		}
		return turns;
	}

	private static void busyWait(long millis) {
		final long end = System.nanoTime() + millis * 1000000;

		// noinspection StatementWithEmptyBody
		while (System.nanoTime() < end) {}
	}
}
