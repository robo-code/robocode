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
import robocode.BulletHitBulletEvent;
import robocode.BulletHitEvent;


/**
 * Fires once straight ahead, and tells what the bullet hit. TestBulletsOnSameLine lets two of them fire at each other.
 *
 * @author Flemming N. Larsen (original)
 */
public class FireStraightAhead extends AdvancedRobot {
	@Override
	public void run() {
		Bullet bullet = null;

		while (bullet == null) {
			bullet = setFireBullet(1);
			execute();
		}
		// noinspection InfiniteLoopStatement
		for (;;) {
			doNothing();
		}
	}

	@Override
	public void onBulletHitBullet(BulletHitBulletEvent event) {
		out.println("Bullet hit a bullet");
	}

	@Override
	public void onBulletHit(BulletHitEvent event) {
		out.println("Bullet hit a robot");
	}
}
