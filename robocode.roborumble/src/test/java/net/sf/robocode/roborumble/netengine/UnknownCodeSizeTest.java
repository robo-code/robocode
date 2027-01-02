/*
 * Copyright (c) 2001-2026 Mathew A. Nelson and Robocode contributors
 * All rights reserved. This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License v1.0
 * which accompanies this distribution, and is available at
 * https://robocode.sourceforge.io/license/epl-v10.html
 */
package net.sf.robocode.roborumble.netengine;


import com.sun.net.httpserver.HttpServer;
import net.sf.robocode.roborumble.battlesengine.PrepareBattles;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Properties;


/**
 * Tests the client with a robot whose JAR file is there, but whose code size cannot be found.
 */
public class UnknownCodeSizeTest {

	@TempDir
	Path dir;

	private final Properties properties = new Properties();

	@BeforeEach
	public void setUp() throws IOException {
		Path repository = Files.createDirectory(dir.resolve("robots"));
		List<String> participants = new ArrayList<String>();

		for (String robot : new String[] {"Alpha 1.0", "Bravo 2.0", "Large 1.0", "Unknown 1.0"}) {
			Files.write(repository.resolve(robot.replace(' ', '_') + ".jar"), new byte[] {1, 2, 3}); // not a JAR file
			participants.add(robot + ",http://localhost/robot.jar");
		}
		set("PARTICIPANTSFILE", "participants.txt", participants);
		set("CODESIZEFILE", "codesize.txt", Arrays.asList("Alpha_1.0=100", "Bravo_2.0=100", "Large_1.0=5000"));
		set("INPUT", "battles.txt", Collections.<String>emptyList());
		properties.setProperty("BOTSREP", repository + "/");
		properties.setProperty("NUMBATTLES", "50");
		properties.setProperty("MELEEBOTS", "2");
	}

	@Test
	public void theRobotIsNotInBattlesOfACompetitionByCodeSize() throws IOException {
		properties.setProperty("RUNONLY", "MINI");

		Assertions.assertTrue(prepareBattles().createBattlesList());

		String battles = battles();
		Assertions.assertTrue(battles.contains("Alpha 1.0"), battles);
		Assertions.assertFalse(battles.contains("Unknown 1.0"), battles);
	}

	@Test
	public void theRobotIsInGeneralBattles() throws IOException {
		Assertions.assertTrue(prepareBattles().createSmartBattlesList());
		Assertions.assertTrue(battles().contains("Unknown 1.0"), battles());

		Assertions.assertTrue(prepareBattles().createMeleeBattlesList());
		Assertions.assertTrue(battles().contains("Unknown 1.0"), battles());
	}

	@Test
	public void theRobotIsNotInPriorityBattlesForACompetitionByCodeSize() throws IOException {
		// All robots need more battles in the competition, but only Alpha and Bravo are known to be small enough
		for (String ratings : new String[] {"RATINGS.MINIBOTS", "RATINGS.MICROBOTS", "RATINGS.NANOBOTS"}) {
			set(ratings, "ratings.txt", Arrays.asList("Alpha_1.0=50,10", "Bravo_2.0=50,10", "Large_1.0=50,10",
					"Unknown_1.0=50,10"));

			Assertions.assertTrue(prepareBattles().createSmartBattlesList());
			assertOnlyAlphaAndBravo("smart battles, " + ratings);

			Assertions.assertTrue(prepareBattles().createMeleeBattlesList());
			assertOnlyAlphaAndBravo("melee battles, " + ratings);

			properties.remove(ratings);
		}
	}

	private void assertOnlyAlphaAndBravo(String message) throws IOException {
		String battles = battles();

		Assertions.assertTrue(battles.contains("Alpha 1.0") && battles.contains("Bravo 2.0"), message + ": " + battles);
		Assertions.assertFalse(battles.contains("Unknown 1.0"), message + ": " + battles);
		Assertions.assertFalse(battles.contains("Large 1.0"), message + ": " + battles);
	}

	@Test
	public void theCodeSizeIsNotToldWithoutRatingsByCodeSize() {
		PrintStream stdout = System.out;
		ByteArrayOutputStream output = new ByteArrayOutputStream();
		System.setOut(new PrintStream(output, true));
		try {
			new BotsDownload("roborumble", properties).notifyServerForOldParticipants();
		} finally {
			System.setOut(stdout);
		}
		Assertions.assertFalse(output.toString().contains("code size"), output.toString());
	}

	@Test
	public void theRobotIsNotRemovedFromTheRatings() throws IOException {
		List<String> removed = Collections.synchronizedList(new ArrayList<String>());
		HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/RemoveOldParticipant", exchange -> {
			byte[] body = exchange.getRequestBody().readAllBytes();
			removed.add(new String(body, StandardCharsets.UTF_8).trim());
			exchange.sendResponseHeaders(200, 2);
			try (OutputStream out = exchange.getResponseBody()) {
				out.write("OK".getBytes(StandardCharsets.UTF_8));
			}
		});
		server.start();
		try {
			properties.setProperty("UPDATEBOTSURL",
					"http://127.0.0.1:" + server.getAddress().getPort() + "/RemoveOldParticipant");
			for (String bots : new String[] {"MINIBOTS", "MICROBOTS", "NANOBOTS"}) {
				properties.setProperty(bots, bots.toLowerCase());
				set("RATINGS." + bots, bots + ".txt", Arrays.asList("Alpha_1.0=50", "Large_1.0=50", "Unknown_1.0=50"));
			}

			new BotsDownload("roborumble", properties).notifyServerForOldParticipants();
		} finally {
			server.stop(0);
		}

		Assertions.assertEquals(Arrays.asList("version=1&game=minibots&name=Large_1.0&dummy=NA",
				"version=1&game=microbots&name=Large_1.0&dummy=NA", "version=1&game=nanobots&name=Large_1.0&dummy=NA"),
				removed);
	}

	private PrepareBattles prepareBattles() throws IOException {
		Path file = dir.resolve("rumble.txt");
		try (OutputStream out = Files.newOutputStream(file)) {
			properties.store(out, null);
		}
		return new PrepareBattles(file.toString());
	}

	private String battles() throws IOException {
		return new String(Files.readAllBytes(dir.resolve("battles.txt")), StandardCharsets.UTF_8);
	}

	private void set(String property, String file, List<String> lines) throws IOException {
		Files.write(dir.resolve(file), lines);
		properties.setProperty(property, dir.resolve(file).toString());
	}
}
