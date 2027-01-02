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

import java.io.IOException;
import java.io.OutputStream;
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
	public void smartBattlesAreMadeWithTheRobot() throws IOException {
		Assertions.assertTrue(prepareBattles().createSmartBattlesList());

		Assertions.assertTrue(battles().contains("Alpha 1.0"), battles());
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
			properties.setProperty("MINIBOTS", "minirumble");
			set("RATINGS.MINIBOTS", "mini.txt", Arrays.asList("Alpha_1.0=50", "Large_1.0=50", "Unknown_1.0=50"));

			new BotsDownload("roborumble", properties).notifyServerForOldParticipants();
		} finally {
			server.stop(0);
		}

		Assertions.assertEquals(Collections.singletonList("version=1&game=minirumble&name=Large_1.0&dummy=NA"), removed);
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
