/*
 * Copyright (c) 2001-2026 Mathew A. Nelson and Robocode contributors
 * All rights reserved. This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License v1.0
 * which accompanies this distribution, and is available at
 * https://robocode.sourceforge.io/license/epl-v10.html
 */
package tested.robots;


import robocode.AdvancedRobot;
import robocode.Bullet;


/**
 * Fires once with each bullet power in {@link #POWERS}, with enough turns in between for the gun to cool down.
 * TestFireWithLowEnergy sets the energy of the robot before each shot.
 */
public class FireWithLowEnergy extends AdvancedRobot {

	public static final int FIRST_SHOT_TURN = 50;
	public static final int TURNS_BETWEEN_SHOTS = 20;

	public static final double[] POWERS = { 3, 0.1, 3, 3, 3, 0, -1, 5, Double.NaN, 3 };

	public void run() {
		for (int shot = 0; shot < POWERS.length; shot++) {
			while (getTime() < FIRST_SHOT_TURN + shot * TURNS_BETWEEN_SHOTS) {
				execute();
			}
			double energyBefore = getEnergy();
			Bullet bullet = setFireBullet(POWERS[shot]);

			out.println("Shot " + shot + ": energy " + energyBefore + ", bullet "
					+ (bullet == null ? "null" : bullet.getPower()) + ", energy left " + getEnergy() + ";");
			execute();
		}
	}
}
