/*
 * Copyright (c) 2001-2026 Mathew A. Nelson and Robocode contributors
 * All rights reserved. This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License v1.0
 * which accompanies this distribution, and is available at
 * https://robocode.sourceforge.io/license/epl-v10.html
 */
package net.sf.robocode.test.robots;


import net.sf.robocode.battle.IBattleManagerBase;
import net.sf.robocode.core.ContainerBase;
import net.sf.robocode.test.helpers.RobocodeTestBed;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import robocode.control.events.TurnEndedEvent;
import robocode.control.snapshot.IBulletSnapshot;
import tested.robots.FireWithLowEnergy;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;


/**
 * Tests that a robot with less energy than the smallest bullet costs cannot fire, and that a robot with enough energy
 * fires with the requested power, limited to 0.1 - 3 and to the energy it has left.
 */
public class TestFireWithLowEnergy extends RobocodeTestBed {
	private static final int ENERGY_LEAD_TURNS = 10;

	/** One shot for each power in FireWithLowEnergy.POWERS. */
	private static final Shot[] SHOTS = {
		new Shot("too little energy", 0.05, null),
		new Shot("exactly the minimum energy", 0.1, 0.1),
		new Shot("exactly the minimum energy, asking for 3", 0.1, 0.1),
		new Shot("just below the minimum energy", Math.nextDown(0.1), null),
		new Shot("asking for more than the energy left", 2, 2.0),
		new Shot("asking for 0", 100, 0.1),
		new Shot("asking for a negative power", 100, 0.1),
		new Shot("asking for more than the maximum", 100, 3.0),
		new Shot("asking for NaN", 100, null),
		// The energy drops after the robot has called setFireBullet, so only the battle can refuse to fire
		new Shot("energy lost after the call", 0.05, null)
	};
	private static final int LATE_SHOT = SHOTS.length - 1;

	@SuppressWarnings("unchecked")
	private final List<Double>[] firedPowers = new List[SHOTS.length];
	private final double[] energyAfter = new double[SHOTS.length];
	private final Set<Integer> seenBulletIds = new HashSet<>();
	private final StringBuilder output = new StringBuilder();

	{
		for (int i = 0; i < SHOTS.length; i++) {
			firedPowers[i] = new ArrayList<>();
		}
	}

	@Test
	public void run() {
		super.run();
	}

	@Override
	public String getRobotName() {
		return "tested.robots.FireWithLowEnergy";
	}

	@Override
	public String getInitialPositions() {
		return "(50,550,0), (700,50,0)"; // The bullets hit the upper wall right away, and never the enemy
	}

	@Override
	public void onTurnEnded(TurnEndedEvent event) {
		super.onTurnEnded(event);
		final int turn = event.getTurnSnapshot().getTurn();

		output.append(event.getTurnSnapshot().getRobots()[0].getOutputStreamSnapshot());

		for (int i = 0; i < SHOTS.length; i++) {
			final Shot shot = SHOTS[i];
			final int fireTurn = FireWithLowEnergy.FIRST_SHOT_TURN + i * FireWithLowEnergy.TURNS_BETWEEN_SHOTS;

			if (turn == (i == LATE_SHOT ? fireTurn : fireTurn - ENERGY_LEAD_TURNS)) {
				setRobotEnergy(shot.energy);
			}
			// The battle fires the bullet in the turn after the robot has asked for it
			if (turn == fireTurn + 1) {
				for (IBulletSnapshot bullet : event.getTurnSnapshot().getBullets()) {
					if (bullet.getOwnerIndex() == 0 && seenBulletIds.add(bullet.getBulletId())) {
						firedPowers[i].add(bullet.getPower());
					}
				}
				energyAfter[i] = event.getTurnSnapshot().getRobots()[0].getEnergy();
			}
		}
	}

	@Override
	protected void runTeardown() {
		final List<Executable> checks = new ArrayList<>();

		for (int i = 0; i < SHOTS.length; i++) {
			final Shot shot = SHOTS[i];
			final int index = i;
			final double left = shot.power == null ? shot.energy : shot.energy - shot.power;

			checks.add(() -> Assertions.assertEquals(shot.power == null ? List.of() : List.of(shot.power),
					firedPowers[index], "Bullets fired in the battle, " + shot.name));
			checks.add(() -> Assertions.assertEquals(left, energyAfter[index], 1e-9,
					"Energy after the shot, " + shot.name));
			if (i != LATE_SHOT) {
				final String expected = "Shot " + i + ": energy " + shot.energy + ", bullet "
						+ (shot.power == null ? "null" : shot.power) + ", energy left " + left + ";";

				checks.add(() -> Assertions.assertTrue(output.toString().contains(expected),
						"What the robot saw, " + shot.name + ": expected <" + expected + "> in:\n" + output));
			}
		}
		Assertions.assertAll(checks);
	}

	private static void setRobotEnergy(double energy) {
		try {
			// The engine has its own class loader, so its classes are looked up by name
			final Object battle = field(ContainerBase.getComponent(IBattleManagerBase.class), "battle");
			final Object robot = ((List<?>) field(battle, "robots")).get(0);

			findField(robot, "energy").setDouble(robot, energy);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private static Object field(Object object, String name) throws ReflectiveOperationException {
		return findField(object, name).get(object);
	}

	private static Field findField(Object object, String name) throws NoSuchFieldException {
		for (Class<?> c = object.getClass(); c != null; c = c.getSuperclass()) {
			try {
				final Field field = c.getDeclaredField(name);

				field.setAccessible(true);
				return field;
			} catch (NoSuchFieldException e) {
				// look in the superclass
			}
		}
		throw new NoSuchFieldException("The field '" + name + "' was not found in " + object.getClass().getName()
				+ ". This test uses private fields of the engine, so update it if the field was renamed.");
	}

	private static class Shot {
		final String name;
		final double energy;
		final Double power; // null when no bullet must be fired

		Shot(String name, double energy, Double power) {
			this.name = name;
			this.energy = energy;
			this.power = power;
		}
	}
}
