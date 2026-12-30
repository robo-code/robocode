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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import robocode.control.events.TurnEndedEvent;
import robocode.control.snapshot.IRobotSnapshot;


/**
 * Two bullets that fly towards each other on exactly the same line must hit each other, and not fly through each other
 * and hit the robots.
 *
 * @author Flemming N. Larsen (original)
 */
public class TestBulletsOnSameLine extends RobocodeTestBed {
	private String positions;
	private final StringBuilder output = new StringBuilder();

	@ParameterizedTest
	@ValueSource(strings = {
		"(100,300,90), (700,300,270)", // horizontal
		"(110,300,90), (700,300,270)", // the bullets meet at another point of their movement in a turn
		"(400,50,0), (400,550,180)" // vertical
	})
	public void run(String positions) {
		this.positions = positions;
		super.run();
	}

	@Override
	public String getRobotName() {
		return "tested.robots.FireStraightAhead";
	}

	@Override
	public String getEnemyName() {
		return "tested.robots.FireStraightAhead";
	}

	@Override
	public String getInitialPositions() {
		return positions;
	}

	@Override
	public void onTurnEnded(TurnEndedEvent event) {
		super.onTurnEnded(event);
		for (IRobotSnapshot robot : event.getTurnSnapshot().getRobots()) {
			output.append(robot.getOutputStreamSnapshot());
		}
	}

	@Override
	protected void runTeardown() {
		Assert.assertEquals(2, output.toString().split("Bullet hit a bullet", -1).length - 1,
				"Robots that were told that their bullet hit a bullet");
		Assert.assertTrue(output.indexOf("Bullet hit a robot") < 0, "The bullets flew through each other");
	}
}
