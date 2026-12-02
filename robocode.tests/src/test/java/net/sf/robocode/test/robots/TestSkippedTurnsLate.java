/*
 * Copyright (c) 2001-2026 Mathew A. Nelson and Robocode contributors
 * All rights reserved. This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License v1.0
 * which accompanies this distribution, and is available at
 * https://robocode.sourceforge.io/license/epl-v10.html
 */
package net.sf.robocode.test.robots;


import net.sf.robocode.test.helpers.Assert;
import net.sf.robocode.test.helpers.RobocodeTestBed;
import org.junit.jupiter.api.Test;
import robocode.control.events.TurnEndedEvent;
import tested.robots.SkipTurnsLate;


/**
 * Tests that a robot running out of time gets SkippedTurnEvents for exactly the turns it skipped, and none for a turn
 * where it was asleep before its commands were loaded.
 *
 * @author Julian Kent (original)
 * @author Flemming N. Larsen (contributor)
 */
public class TestSkippedTurnsLate extends RobocodeTestBed {
	private int onTimeAfterLateTurn;
	private int missedWakeups;
	private final StringBuilder wrongSkips = new StringBuilder();

	@Test
	public void run() {
		super.run();
	}

	@Override
	public String getRobotName() {
		return "tested.robots.SkipTurnsLate";
	}

	@Override
	public void onTurnEnded(TurnEndedEvent event) {
		super.onTurnEnded(event);
		final int turn = event.getTurnSnapshot().getTurn();

		if (turn >= SkipTurnsLate.FIRST_LATE_TURN && turn <= SkipTurnsLate.LAST_LATE_TURN) {
			// Hold the battle, so the late robot is asleep before its commands are loaded in the next turn
			try {
				Thread.sleep(150);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		}
		for (String line : event.getTurnSnapshot().getRobots()[0].getOutputStreamSnapshot().split("\n")) {
			if (line.startsWith("On time after late turn")) {
				onTimeAfterLateTurn++;
			} else if (line.startsWith("Missed wake-up")) {
				missedWakeups++;
			} else if (line.startsWith("Wrong skipped turns")) {
				wrongSkips.append(line).append('\n');
			}
		}
	}

	@Override
	protected void runTeardown() {
		Assert.assertTrue(wrongSkips.length() == 0, "The skipped turns were wrong:\n" + wrongSkips);
		Assert.assertEquals(SkipTurnsLate.LAST_LATE_TURN - SkipTurnsLate.FIRST_LATE_TURN + 1, onTimeAfterLateTurn,
				"Turns where the robot was asleep before its commands were loaded");
		Assert.assertEquals(1, missedWakeups, "Turns where the robot missed the next wake-ups");
	}
}
