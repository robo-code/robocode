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
import robocode.control.snapshot.IRobotSnapshot;
import tested.robots.SlowMessageSender;

import java.util.ArrayList;
import java.util.List;


/**
 * A team message must be delivered once, also when the robot that sent it misses the next turns, so that the battle goes
 * on with its last commands.
 *
 * @author Flemming N. Larsen (original)
 */
public class TestMessagesOfSlowSender extends RobocodeTestBed {
	private final List<String> received = new ArrayList<>();
	private int missedTurns;

	@Test
	public void run() {
		super.run();
	}

	@Override
	public String getRobotName() {
		return "tested.robots.SlowSenderTeam";
	}

	@Override
	public int getExpectedRobotCount(String list) {
		return 3;
	}

	@Override
	public void onTurnEnded(TurnEndedEvent event) {
		super.onTurnEnded(event);
		for (IRobotSnapshot robot : event.getTurnSnapshot().getRobots()) {
			for (String line : robot.getOutputStreamSnapshot().split("\n")) {
				if (line.startsWith("Received ")) {
					received.add(line.trim());
				} else if (line.startsWith("Missed turns")) {
					missedTurns++;
				}
			}
		}
	}

	@Override
	protected void runTeardown() {
		final List<String> sent = new ArrayList<>();

		for (int number = 0; number < SlowMessageSender.MESSAGES; number++) {
			sent.add("Received " + number);
		}
		Assert.assertEquals(SlowMessageSender.MESSAGES, missedTurns, "Times the sender missed turns after a message");
		Assert.assertEquals(sent, received, "The messages received");
	}
}
