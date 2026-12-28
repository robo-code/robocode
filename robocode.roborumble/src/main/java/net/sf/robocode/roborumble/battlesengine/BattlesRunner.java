/*
 * Copyright (c) 2001-2026 Mathew A. Nelson and Robocode contributors
 * All rights reserved. This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License v1.0
 * which accompanies this distribution, and is available at
 * https://robocode.sourceforge.io/license/epl-v10.html
 */
package net.sf.robocode.roborumble.battlesengine;


import net.sf.robocode.io.FileUtil;
import net.sf.robocode.io.Logger;
import robocode.control.*;
import robocode.control.events.BattleAdaptor;
import robocode.control.events.BattleCompletedEvent;
import robocode.control.events.BattleErrorEvent;

import java.io.*;
import java.nio.file.Files;
import java.util.*;


/**
 * The BattlesRunner is running battles.
 * Reads a file with the battles to be runned and outputs the results in another file.
 * Controlled by properties files.
 *
 * @author Albert Perez (original)
 * @author Flemming N. Larsen (contributor)
 * @author Joachim Hofer (contributor)
 * @author Pavel Savara (contributor)
 * @author Robert D. Maupin (contributor)
 */
public class BattlesRunner {
	// How long to wait in milliseconds before going on when the robot data could not be deleted
	private static final long CLEARDATA_RETRY_WAIT = 60000;

	private final BattlesFile inputfile;
	private final int numrounds;
	private final int fieldlen;
	private final int fieldhei;
	private final boolean hidenames;
	private final String outfile;
	// The settings saved with each battle's results, which an upload may only read much later
	private final StringBuilder resultSettings = new StringBuilder();
	private final String user;
	private final String game;
	private final boolean cleardata;
	private static RobotResults[] lastResults;
	private static IRobocodeEngine engine;

	public BattlesRunner(String game, Properties parameters) {

		inputfile = new BattlesFile(parameters.getProperty("INPUT", ""));
		numrounds = Integer.parseInt(parameters.getProperty("ROUNDS", "10"));
		fieldlen = Integer.parseInt(parameters.getProperty("FIELDL", "800"));
		fieldhei = Integer.parseInt(parameters.getProperty("FIELDH", "600"));
		hidenames = parameters.getProperty("HIDENAMES", "NOT").equals("YES");
		if (hidenames) {
			resultSettings.append(",HIDENAMES=YES");
		}
		outfile = parameters.getProperty("OUTPUT", "");
		user = parameters.getProperty("USER", "");
		this.game = game;
		cleardata = parameters.getProperty("CLEARDATA", "NOT").equals("YES");
		if (cleardata) {
			resultSettings.append(",CLEARDATA=YES");
		}

		initialize();
	}

	private void initialize() {
		if (engine == null) {
			engine = new RobocodeEngine();
			engine.addBattleListener(new BattleObserver());
		}
	}

	public String getVersion() {
		return (engine != null) ? engine.getVersion() : null;
	}
	
	/**
	 * Runs the battles in the input file.
	 *
	 * @return the number of battles that were run.
	 */
	public int runBattlesImpl(boolean melee) {
		// Initialize objects
		BattlefieldSpecification field = new BattlefieldSpecification(fieldlen, fieldhei);
		BattleSpecification battle = new BattleSpecification(numrounds, field, (new RobotSpecification[2]));

		// Read input file
		ArrayList<RumbleBattle> rumbleBattles = new ArrayList<RumbleBattle>();
		if (inputfile.readRumbleBattles(rumbleBattles)) {
			return 0;
		}

		// open output file
		PrintStream outtxt = getRedirectedOutput();
		if (outtxt == null) {
			return 0;
		}

		// run battle
		int index = 0;
		int battlesRun = 0;

		while (index < rumbleBattles.size()) {
			RumbleBattle rumbleBattle = rumbleBattles.get(index);

			String enemies = getEnemies(melee, rumbleBattle.getBots());

			System.out.println("Fighting battle " + (index) + " ... " + enemies);

			final RobotSpecification[] robotsList = engine.getLocalRepository(enemies);

			if (robotsList.length > 1) {
				final String team0 = robotsList[0].getTeamId();
				final String teamLast = robotsList[robotsList.length - 1].getTeamId();

				if (team0 == null || !team0.equals(teamLast)) {
					final BattleSpecification specification = new BattleSpecification(battle.getBattlefield(),
							battle.getNumRounds(), battle.getInactivityTime(), battle.getGunCoolingRate(),
							battle.getSentryBorderSize(), hidenames, robotsList);

					lastResults = null;
					if (cleardata && !clearRobotData(FileUtil.getRobotsDataDir(), CLEARDATA_RETRY_WAIT)) {
						// The results would claim that the data was cleared
						Logger.realErr.println("Skipping battle because the robot data could not be deleted: " + enemies);
					} else {
						engine.runBattle(specification, true);
						battlesRun++;
						if (lastResults != null && lastResults.length > 1) {
							dumpResults(outtxt, lastResults, rumbleBattle, melee);
						}
					}
				}
			} else {
				System.err.println("Skipping battle because can't load robots: " + enemies);
			}
			index++;
		}

		// close
		outtxt.close();
		return battlesRun;
	}

	/**
	 * Deletes the data robots saved. A robot may have left a file open for reading, which keeps it from being deleted
	 * on Windows until the stream is garbage collected, so this collects the garbage before trying again. If that does
	 * not help either, it waits, so that a client that cannot fight does not keep asking the server for the ratings.
	 *
	 * @return true if nothing is left of the data; false otherwise.
	 */
	static boolean clearRobotData(File data, long waitAfterFailure) {
		if (deleteContents(data)) {
			return true;
		}
		System.gc();
		pause(100); // A separate thread closes the stream after the collection
		if (deleteContents(data)) {
			return true;
		}
		pause(waitAfterFailure);
		return false;
	}

	private static void pause(long milliseconds) {
		try {
			Thread.sleep(milliseconds);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	/**
	 * Deletes everything in a directory. For the robot data directory this is safe between battles, as
	 * a robot gets back the data in its jar when a battle starts.
	 *
	 * @return true if nothing is left in the directory; false otherwise. A missing directory counts as empty.
	 */
	static boolean deleteContents(File directory) {
		final File[] files = directory.listFiles();

		if (files == null) {
			if (directory.exists()) {
				Logger.realErr.println("Could not read " + directory);
				return false;
			}
			return true;
		}
		boolean deleted = true;

		for (File file : files) {
			boolean isDirectory = file.isDirectory() && !Files.isSymbolicLink(file.toPath());

			if (isDirectory && !deleteContents(file)) {
				deleted = false; // What could not be deleted has been reported, and keeps this directory from being deleted
			} else if (!file.delete()) {
				Logger.realErr.println("Could not delete " + file);
				deleted = false;
			}
		}
		return deleted;
	}

	private String getEnemies(boolean melee, String[] bots) {
		String enemies;

		if (melee) {
			StringBuilder eb = new StringBuilder();

			for (int i = 0; i < bots.length; i++) {
				if (i > 0) {
					eb.append(',');
				}
				eb.append(bots[i]);
			}
			enemies = eb.toString();
		} else {
			enemies = bots[0] + "," + bots[1];
		}
		return enemies;
	}

	private PrintStream getRedirectedOutput() {
		try {
			return new PrintStream(new BufferedOutputStream(new FileOutputStream(outfile, true)), true);
		} catch (IOException e) {
			System.out.println("Not able to open output file ... Aborting");
			System.out.println(e);
			return null;
		}
	}

	private void dumpResults(PrintStream outtxt, RobotResults[] results, RumbleBattle rumbleBattle, boolean melee) {
		final String BOT_INDEX_PATTERN = "\\[.*\\]";

		for (int i = 0; i < results.length; i++) {
			for (int j = 0; j < results.length; j++) {
				if (i < j) {
					RobotSpecification bot1 = results[i].getRobot();
					RobotSpecification bot2 = results[j].getRobot();

					String name1 = bot1.getTeamId() != null
							? bot1.getTeamId().replaceAll(BOT_INDEX_PATTERN, "")
							: bot1.getNameAndVersion();
					String name2 = bot2.getTeamId() != null
							? bot2.getTeamId().replaceAll(BOT_INDEX_PATTERN, "")
							: bot2.getNameAndVersion();

					if (rumbleBattle.shouldDumpResult(name1) || rumbleBattle.shouldDumpResult(name2)) {
						int points1 = results[i].getScore();
						int points2 = results[j].getScore();
						int bullets1 = results[i].getBulletDamage();
						int bullets2 = results[j].getBulletDamage();
						int survival1 = results[i].getFirsts();
						int survival2 = results[j].getFirsts();

						outtxt.println(
								game + "," + numrounds + "," + fieldlen + "x" + fieldhei + "," + user + ","
										+ System.currentTimeMillis() + "," + rumbleBattle.getRunonly() + resultSettings);
						outtxt.println(name1 + "," + points1 + "," + bullets1 + "," + survival1);
						outtxt.println(name2 + "," + points2 + "," + bullets2 + "," + survival2);
					}
				}
			}
		}
		if (melee) {
			System.out.println(
					"RESULT = " + results[0].getRobot().getNameAndVersion() + " wins, "
					+ results[1].getRobot().getNameAndVersion() + " is second.");
		} else {
			RobotSpecification winnerBot = results[0].getRobot();
			String winnerBotName = winnerBot.getTeamId() != null
					? winnerBot.getTeamId().replaceAll(BOT_INDEX_PATTERN, "")
					: winnerBot.getNameAndVersion(); 

			System.out.println(
					"RESULT = " + winnerBotName + " wins " + results[0].getScore() + " to " + results[1].getScore());
		}
	}

	class BattleObserver extends BattleAdaptor {
		@Override
		public void onBattleError(final BattleErrorEvent event) {
			Logger.realErr.println(event.getError());
		}

		@Override
		public void onBattleCompleted(final BattleCompletedEvent event) {
			lastResults = RobotResults.convertResults(event.getSortedResults());
		}
	}
}
