/*
 * Copyright (c) 2001-2026 Mathew A. Nelson and Robocode contributors
 * All rights reserved. This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License v1.0
 * which accompanies this distribution, and is available at
 * https://robocode.sourceforge.io/license/epl-v10.html
 */
package net.sf.robocode.roborumble.netengine;


import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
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
import java.util.function.Function;


/**
 * @author Robert Maupin (original)
 */
public class ResultsUploadTest {

	private static final String GAME = "roborumble";

	@TempDir
	Path dir;

	private HttpServer server;
	private final List<String> paths = Collections.synchronizedList(new ArrayList<String>());
	private final List<List<String>> bodies = Collections.synchronizedList(new ArrayList<List<String>>());

	/** Answers a batch upload, given the lines of the request. Null means the server has no batch upload. */
	private Function<List<String>, String> batchAnswer;

	@BeforeEach
	public void startServer() throws IOException {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/UploadedResultsBatch", exchange -> {
			List<String> lines = record(exchange);
			if (batchAnswer == null) {
				answer(exchange, 404, "Not Found");
			} else {
				answer(exchange, 200, batchAnswer.apply(lines));
			}
		});
		server.createContext("/UploadedResults", exchange -> {
			record(exchange);
			answer(exchange, 200, "OK. Alpha vs Bravo added to queue in 3ms");
		});
		server.start();
	}

	@AfterEach
	public void stopServer() {
		server.stop(0);
	}

	@Test
	public void aHeaderCanHoldSeveralSettings() {
		String[] header = "game,35,800x600,user,1000,GENERAL,ONE=YES,TWO=YES".split(",");

		Assertions.assertTrue(ResultsUpload.hasSetting(header, "ONE=YES"));
		Assertions.assertTrue(ResultsUpload.hasSetting(header, "TWO=YES"));
		Assertions.assertFalse(ResultsUpload.hasSetting(header, "THREE=YES"));
	}

	@Test
	public void aHeaderFromAnEarlierClientHasNoSettings() {
		Assertions.assertFalse(ResultsUpload.hasSetting("game,35,800x600,user,1000,GENERAL".split(","), "ONE=YES"));
		Assertions.assertFalse(ResultsUpload.hasSetting("game,35,800x600,user,1000".split(","), "ONE=YES"));
	}

	@Test
	public void onlyTheSettingsCount() {
		Assertions.assertFalse(ResultsUpload.hasSetting("game,35,800x600,ONE=YES,1000,ONE=YES".split(","), "ONE=YES"));
	}

	@Test
	public void theBatchUrlIsOnlyUsedForTheUploadUrlOfLiteRumble() {
		Assertions.assertEquals("https://rumble.robowiki.net/UploadedResultsBatch",
				ResultsUpload.batchResultsUrl("https://rumble.robowiki.net/UploadedResults"));
		Assertions.assertNull(ResultsUpload.batchResultsUrl("https://example.org/upload"));
	}

	@Test
	public void allResultsAreUploadedInOneRequest() throws IOException {
		batchAnswer = lines -> "[Alpha_1.0,Charlie_3.0]\n" + allOk(lines.size()) + "3 results handled in 5ms\n";
		writeResults(3);

		upload(defaultProperties());

		Assertions.assertEquals(Collections.singletonList("/UploadedResultsBatch"), paths);
		Assertions.assertEquals(3, bodies.get(0).size());
		for (String line : bodies.get(0)) {
			Assertions.assertTrue(line.startsWith("game=" + GAME + "&version=1&client=1.14.1"), line);
		}
		Assertions.assertFalse(Files.exists(resultsFile()), "all results were uploaded");
		Assertions.assertEquals(Collections.singletonList("Alpha 1.0,Charlie 3.0,SERVER"),
				Files.readAllLines(dir.resolve("priority.txt")));
	}

	@Test
	public void theResultsTheServerDidNotTakeAreKeptForTheNextUpload() throws IOException {
		// The second is refused, and the third gets no answer
		batchAnswer = lines -> "1: OK. Alpha vs Bravo added to queue\n2: ERROR. Try again later\n";
		writeResults(3);

		upload(defaultProperties());

		Assertions.assertEquals(battles(1, 2), Files.readAllLines(resultsFile()));
	}

	@Test
	public void allResultsAreKeptWhenTheBatchUploadFails() throws IOException {
		batchAnswer = lines -> {
			throw new IllegalStateException("the server failed");
		};
		writeResults(2);

		upload(defaultProperties());

		Assertions.assertEquals(battles(0, 1), Files.readAllLines(resultsFile()));
	}

	@Test
	public void theResultsAreUploadedOneAtATimeWhenTheServerHasNoBatchUpload() throws IOException {
		batchAnswer = null;
		writeResults(3);

		upload(defaultProperties());

		Assertions.assertEquals(Arrays.asList("/UploadedResultsBatch", "/UploadedResults", "/UploadedResults",
				"/UploadedResults"), paths);
		Assertions.assertFalse(Files.exists(resultsFile()), "all results were uploaded");
	}

	@Test
	public void theResultsAreUploadedOneAtATimeToAnotherServer() throws IOException {
		server.createContext("/upload", exchange -> {
			record(exchange);
			answer(exchange, 200, "OK. Alpha vs Bravo added to queue in 3ms");
		});
		writeResults(2);
		Properties properties = defaultProperties();
		properties.setProperty("RESULTSURL", url("/upload"));

		upload(properties);

		Assertions.assertEquals(Arrays.asList("/upload", "/upload"), paths);
		Assertions.assertFalse(Files.exists(resultsFile()), "all results were uploaded");
	}

	@Test
	public void manyResultsAreSplitIntoBatches() throws IOException {
		batchAnswer = lines -> allOk(lines.size());
		int count = 2 * ResultsUpload.MAX_BATCH_SIZE + 50;
		writeResults(count);

		upload(defaultProperties());

		List<Integer> sizes = new ArrayList<Integer>();
		for (List<String> body : bodies) {
			sizes.add(body.size());
		}
		Assertions.assertEquals(Arrays.asList(ResultsUpload.MAX_BATCH_SIZE, ResultsUpload.MAX_BATCH_SIZE, 50), sizes);
		Assertions.assertFalse(Files.exists(resultsFile()), "all results were uploaded");
	}

	@Test
	public void aBattleIsKeptOnceWhenItFailsInSeveralCompetitions() throws IOException {
		batchAnswer = lines -> "";
		writeResults(1);
		Files.write(dir.resolve("codesize.txt"), Arrays.asList("Alpha_1.0=100", "Bravo_2.0=100"));
		Properties properties = defaultProperties();
		properties.setProperty("CODESIZEFILE", dir.resolve("codesize.txt").toString());
		properties.setProperty("MINIBOTS", "minirumble");
		properties.setProperty("MICROBOTS", "microrumble");

		upload(properties);

		Assertions.assertEquals(3, bodies.get(0).size(), "one result for each competition");
		Assertions.assertEquals(battle(0), Files.readAllLines(resultsFile()));
	}

	@Test
	public void aPriorityBattleWithARobotWithoutVersionIsSaved() {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		PrintStream out = new PrintStream(bytes, true);

		ResultsUpload.savePriorityBattle("[Alpha,Bravo_2.0]", out);
		ResultsUpload.savePriorityBattle("[Alpha]", out);

		Assertions.assertEquals("Alpha,Bravo 2.0,SERVER" + System.lineSeparator(), bytes.toString());
	}

	private void upload(Properties properties) {
		new ResultsUpload(GAME, properties, "1.14.1").uploadResults();
	}

	private Properties defaultProperties() throws IOException {
		Properties properties = new Properties();
		properties.setProperty("OUTPUT", resultsFile().toString());
		properties.setProperty("RESULTSURL", url("/UploadedResults"));
		properties.setProperty("TEMP", Files.createDirectories(dir.resolve("temp")).toString() + "/");
		properties.setProperty("USER", "tester");
		properties.setProperty("BATTLESNUMFILE", dir.resolve("battlesnumber.txt").toString());
		properties.setProperty("PRIORITYBATTLESFILE", dir.resolve("priority.txt").toString());
		return properties;
	}

	private String url(String path) {
		return "http://127.0.0.1:" + server.getAddress().getPort() + path;
	}

	private Path resultsFile() {
		return dir.resolve("results.txt");
	}

	private void writeResults(int count) throws IOException {
		List<String> lines = new ArrayList<String>();
		for (int i = 0; i < count; i++) {
			lines.addAll(battle(i));
		}
		Files.write(resultsFile(), lines);
	}

	/** The lines of the given battles in the results file. */
	private static List<String> battles(int... indexes) {
		List<String> lines = new ArrayList<String>();
		for (int i : indexes) {
			lines.addAll(battle(i));
		}
		return lines;
	}

	/** The three lines of a battle in the results file. */
	private static List<String> battle(int i) {
		return Arrays.asList(GAME + ",35,800x600,tester," + (1000000 + i) + ",GENERAL", "Alpha 1.0,60" + i + ",300,20",
				"Bravo 2.0,40" + i + ",200,15");
	}

	private static String allOk(int count) {
		StringBuilder answer = new StringBuilder();
		for (int n = 1; n <= count; n++) {
			answer.append(n).append(": OK. Alpha vs Bravo added to queue\n");
		}
		return answer.toString();
	}

	private List<String> record(HttpExchange exchange) throws IOException {
		byte[] body = readAll(exchange);
		List<String> lines = new ArrayList<String>();
		for (String line : new String(body, StandardCharsets.UTF_8).split("\r?\n")) {
			if (!line.isEmpty()) {
				lines.add(line);
			}
		}
		paths.add(exchange.getRequestURI().getPath());
		bodies.add(lines);
		return lines;
	}

	private static byte[] readAll(HttpExchange exchange) throws IOException {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		byte[] buffer = new byte[8192];
		int n;
		while ((n = exchange.getRequestBody().read(buffer)) > 0) {
			out.write(buffer, 0, n);
		}
		return out.toByteArray();
	}

	private static void answer(HttpExchange exchange, int status, String text) throws IOException {
		byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
		exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
		if (bytes.length > 0) {
			try (OutputStream out = exchange.getResponseBody()) {
				out.write(bytes);
			}
		}
		exchange.close();
	}
}
