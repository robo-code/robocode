/*
 * Copyright (c) 2001-2026 Mathew A. Nelson and Robocode contributors
 * All rights reserved. This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License v1.0
 * which accompanies this distribution, and is available at
 * https://robocode.sourceforge.io/license/epl-v10.html
 */
package tested.robots;


import robocode.MessageEvent;
import robocode.TeamRobot;

import java.io.IOException;


/**
 * The first member of SlowSenderTeam sends numbered messages, and misses some turns after each of them. The other member
 * prints the messages it receives.
 *
 * @author Flemming N. Larsen (original)
 */
public class SlowMessageSender extends TeamRobot {
	public static final int MESSAGES = 3;
	private static final int FIRST_MESSAGE_TURN = 20;

	@Override
	public void run() {
		if (getName().endsWith("(1)")) {
			while (getTime() < FIRST_MESSAGE_TURN) {
				execute();
			}
			for (int number = 0; number < MESSAGES; number++) {
				try {
					broadcastMessage(number);
				} catch (IOException e) {
					out.println("Could not send: " + e);
				}
				execute();
				// The battle goes on with the last commands of the robot, which have the message in them
				final long time = getTime();

				busyWait(60);
				execute();
				if (getTime() > time + 1) {
					out.println("Missed turns");
				}
				for (int i = 0; i < 5; i++) {
					execute();
				}
			}
		}
		// noinspection InfiniteLoopStatement
		for (;;) {
			doNothing();
		}
	}

	@Override
	public void onMessageReceived(MessageEvent event) {
		out.println("Received " + event.getMessage());
	}

	private static void busyWait(long millis) {
		final long end = System.nanoTime() + millis * 1000000;

		// noinspection StatementWithEmptyBody
		while (System.nanoTime() < end) {}
	}
}
