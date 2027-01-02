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
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.lang.reflect.Field;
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

	/** The HTTP status of a batch upload, when the server has it. */
	private int batchStatus = 200;

	/** Whether the connection is closed in the middle of the answer of a batch upload. */
	private boolean cutOffBatchAnswer;

	/** Where a batch upload is redirected to, or null. */
	private String batchLocation;

	/** The HTTP status of an upload of one result. */
	private int singleStatus = 200;

	/** Answers an upload of one result, given its line. */
	private Function<String, String> singleAnswer = line -> "OK. Alpha vs Bravo added to queue in 3ms";

	@BeforeEach
	public void startServer() throws IOException {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/UploadedResultsBatch", exchange -> {
			List<String> lines = record(exchange);
			if (batchLocation != null) {
				exchange.getResponseHeaders().set("Location", batchLocation);
			}
			if (cutOffBatchAnswer) {
				exchange.sendResponseHeaders(200, 0); // chunked, so the client can tell that the end is missing
				exchange.getResponseBody().write(batchAnswer.apply(lines).getBytes(StandardCharsets.UTF_8));
				exchange.getResponseBody().flush();
				throw new IOException("the connection was cut off");
			}
			if (batchAnswer == null) {
				answer(exchange, 404, "Not Found");
			} else {
				answer(exchange, batchStatus, batchAnswer.apply(lines));
			}
		});
		server.createContext("/UploadedResults", exchange -> {
			List<String> lines = record(exchange);
			answer(exchange, singleStatus, singleAnswer.apply(lines.get(0)));
		});
		server.createContext("/Moved", exchange -> {
			record(exchange);
			answer(exchange, 200, allOk(2));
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

		Assertions.assertEquals(kept(1, 2), Files.readAllLines(resultsFile()));
	}

	@Test
	public void allResultsAreKeptWhenTheBatchUploadFails() throws IOException {
		batchAnswer = lines -> {
			throw new IllegalStateException("the server failed");
		};
		singleStatus = 503;
		writeResults(2);

		upload(defaultProperties());

		// HttpURLConnection must not send the batch again by itself when the connection is closed
		Assertions.assertEquals(Arrays.asList("/UploadedResultsBatch", "/UploadedResults"), paths);
		Assertions.assertEquals(kept(0, 1), Files.readAllLines(resultsFile()));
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
	public void aBattleIsKeptOnlyForTheCompetitionsItCouldNotBeUploadedTo() throws IOException {
		// The battle is taken by the general competition and the MiniRumble, but not by the MicroRumble
		batchAnswer = lines -> "1: OK. Alpha vs Bravo added to queue\n2: OK. Alpha vs Bravo added to queue\n";
		writeResults(1);
		Properties properties = withRelatedCompetitions(defaultProperties());

		upload(properties);

		Assertions.assertEquals(3, bodies.get(0).size(), "one result for each competition");
		List<String> kept = Files.readAllLines(resultsFile());
		Assertions.assertEquals(Arrays.asList(battle(0).get(0) + ",RETRY=microrumble", battle(0).get(1),
				battle(0).get(2)), kept);

		// The next upload only sends it to the MicroRumble
		batchAnswer = lines -> allOk(lines.size());
		bodies.clear();

		upload(properties);

		Assertions.assertEquals(1, bodies.get(0).size());
		Assertions.assertTrue(bodies.get(0).get(0).startsWith("game=microrumble&"), bodies.get(0).get(0));
		Assertions.assertFalse(Files.exists(resultsFile()), "the battle was uploaded");
	}

	@Test
	public void aBattleIsKeptForEachCompetitionItCouldNotBeUploadedTo() throws IOException {
		batchAnswer = lines -> "1: ERROR. Try again later\n";
		writeResults(1);

		upload(withRelatedCompetitions(defaultProperties()));

		List<String> expected = new ArrayList<String>();
		for (String competition : Arrays.asList(GAME, "minirumble", "microrumble")) {
			expected.add(battle(0).get(0) + ",RETRY=" + competition);
			expected.addAll(battle(0).subList(1, 3));
		}
		Assertions.assertEquals(expected, Files.readAllLines(resultsFile()));
	}

	@Test
	public void aRetriedBattleGetsTheMatchTypeWhenItsHeaderHasNone() {
		Assertions.assertEquals("game,35,800x600,user,1000,GENERAL,RETRY=minirumble",
				ResultsUpload.retryHeader("game,35,800x600,user,1000", "minirumble"));
		Assertions.assertEquals("game,35,800x600,user,1000,MINI,HIDENAMES=YES,RETRY=minirumble",
				ResultsUpload.retryHeader("game,35,800x600,user,1000,MINI,HIDENAMES=YES", "minirumble"));
		Assertions.assertEquals("game,35,800x600,user,1000,GENERAL,RETRY=minirumble",
				ResultsUpload.retryHeader("game,35,800x600,user,1000,GENERAL,RETRY=minirumble", "minirumble"));
	}

	@Test
	public void theResultsAreUploadedOneAtATimeWhenTheServerDoesNotHandleTheBatch() throws IOException {
		for (int status : new int[] {301, 302, 400, 403, 405, 410, 413, 501}) {
			batchStatus = status;
			batchAnswer = lines -> "Not here";
			batchLocation = status < 400 ? url("/Moved") : null;
			paths.clear();
			writeResults(2);

			upload(defaultProperties());

			Assertions.assertEquals(Arrays.asList("/UploadedResultsBatch", "/UploadedResults", "/UploadedResults"),
					paths, "HTTP status " + status);
			Assertions.assertFalse(Files.exists(resultsFile()), "all results were uploaded with status " + status);
		}
	}

	@Test
	public void theResultsAreUploadedOneAtATimeWhenTheBatchIsNotAnswered() throws IOException {
		batchAnswer = lines -> "<html><body>Welcome</body></html>\n";
		writeResults(2);

		upload(defaultProperties());

		Assertions.assertEquals(Arrays.asList("/UploadedResultsBatch", "/UploadedResults", "/UploadedResults"), paths);
		Assertions.assertFalse(Files.exists(resultsFile()), "all results were uploaded");
	}

	@Test
	public void theResultsAreKeptOnATemporaryErrorOfTheServer() throws IOException {
		for (int status : new int[] {408, 429, 500, 502, 503, 504}) {
			batchStatus = status;
			batchAnswer = lines -> "Try again later";
			singleStatus = 503;
			paths.clear();
			writeResults(2);

			upload(defaultProperties());

			Assertions.assertEquals(Arrays.asList("/UploadedResultsBatch", "/UploadedResults"), paths,
					"HTTP status " + status);
			Assertions.assertEquals(kept(0, 1), Files.readAllLines(resultsFile()), "HTTP status " + status);
		}
	}

	@Test
	public void noMoreBatchesAreSentWhenTheServerCannotTakeAResultAfterATemporaryError() throws IOException {
		batchStatus = 503;
		batchAnswer = lines -> "Try again later";
		singleStatus = 503;
		writeResults(ResultsUpload.MAX_BATCH_SIZE + 2);

		upload(defaultProperties());

		Assertions.assertEquals(Arrays.asList("/UploadedResultsBatch", "/UploadedResults"), paths);
		Assertions.assertEquals(ResultsUpload.MAX_BATCH_SIZE + 2, Files.readAllLines(resultsFile()).size() / 3);
	}

	@Test
	public void theResultsAreUploadedOneAtATimeWhenTheServerTakesOneAfterATemporaryError() throws IOException {
		batchStatus = 503;
		batchAnswer = lines -> "Try again later";
		writeResults(3);

		upload(defaultProperties());

		Assertions.assertEquals(Arrays.asList("/UploadedResultsBatch", "/UploadedResults", "/UploadedResults",
				"/UploadedResults"), paths);
		Assertions.assertFalse(Files.exists(resultsFile()), "all results were uploaded");
	}

	@Test
	public void onlyTheResultsWithoutAnAnswerAreUploadedAgainWhenTheAnswerIsCutOff() throws IOException {
		batchAnswer = lines -> "1: OK. Alpha vs Bravo added to queue\n";
		cutOffBatchAnswer = true;
		writeResults(3);

		upload(defaultProperties());

		Assertions.assertEquals(Arrays.asList("/UploadedResultsBatch", "/UploadedResults", "/UploadedResults"), paths);
		Assertions.assertTrue(bodies.get(1).get(0).contains("&time=1000001&"), bodies.get(1).get(0));
		Assertions.assertTrue(bodies.get(2).get(0).contains("&time=1000002&"), bodies.get(2).get(0));
		Assertions.assertFalse(Files.exists(resultsFile()), "all results were uploaded");
	}

	@Test
	public void aRobotWithTheNameOfTheGameIsNoHeader() throws IOException {
		batchAnswer = lines -> allOk(lines.size());
		Files.write(resultsFile(), Arrays.asList(battle(0).get(0), "abc." + GAME + ".Alpha 1.0,600,300,20",
				"Bravo 2.0,400,200,15"));

		upload(defaultProperties());

		Assertions.assertEquals(1, bodies.get(0).size());
		Assertions.assertTrue(bodies.get(0).get(0).contains("&fname=abc." + GAME + ".Alpha 1.0&"), bodies.get(0).get(0));
	}

	@Test
	public void anAnswerOfOneResultCanStartWithASpace() throws IOException {
		batchAnswer = null;
		singleAnswer = line -> " OK. Alpha vs Bravo received";
		writeResults(1);

		upload(defaultProperties());

		Assertions.assertFalse(Files.exists(resultsFile()), "the result was uploaded");
	}

	@Test
	public void aRefusedResultDoesNotHoldBackTheOthersAfterATemporaryError() throws IOException {
		batchStatus = 503;
		batchAnswer = lines -> "Try again later";
		singleAnswer = line -> line.contains("&time=1000000&") ? "ERROR. Refused" : "OK. Added to queue";
		writeResults(3);

		upload(defaultProperties());

		Assertions.assertEquals(kept(0), Files.readAllLines(resultsFile()));
	}

	@Test
	public void aBattleIsTooOldAfter24Hours() {
		long now = 1800000000000L;
		long day = 24 * 60 * 60 * 1000L;

		Assertions.assertFalse(ResultsUpload.isTooOld(String.valueOf(now - day), now));
		Assertions.assertTrue(ResultsUpload.isTooOld(String.valueOf(now - day - 1), now));
		Assertions.assertTrue(ResultsUpload.isTooOld("12x", now), "the time cannot be read");
	}

	@Test
	public void nothingIsUploadedWhenTheFileForTheKeptResultsCannotBeOpened() throws IOException {
		batchAnswer = lines -> "1: OK. Alpha vs Bravo added to queue\n2: ERROR. Try again later\n";
		writeResults(2);
		List<String> before = Files.readAllLines(resultsFile());
		Files.createDirectory(dir.resolve("results.txt.new")); // a directory cannot be opened for writing
		Files.write(dir.resolve("priority.txt"), Collections.singletonList("Alpha 1.0,Bravo 2.0,SERVER"));

		upload(defaultProperties());

		Assertions.assertEquals(Collections.emptyList(), paths);
		Assertions.assertEquals(1, Files.readAllLines(dir.resolve("priority.txt")).size(), "the battles are still there");
		Assertions.assertEquals(before, Files.readAllLines(resultsFile()));
	}

	@Test
	public void theResultsFileIsNotReplacedWhenTheKeptResultsAreNotWritten() throws IOException {
		batchAnswer = lines -> "1: OK. Alpha vs Bravo added to queue\n2: ERROR. Try again later\n";
		writeResults(2);
		List<String> before = Files.readAllLines(resultsFile());

		new ResultsUpload(GAME, defaultProperties(), "1.14.1") {
			@Override
			PrintStream openKeptFile(File file) throws IOException {
				super.openKeptFile(file).close(); // makes the file
				return new PrintStream(new OutputStream() {
					@Override
					public void write(int b) throws IOException {
						throw new IOException("the disk is full");
					}
				});
			}
		}.uploadResults();

		Assertions.assertEquals(Collections.singletonList("/UploadedResultsBatch"), paths, "the results were uploaded");
		Assertions.assertEquals(before, Files.readAllLines(resultsFile()));
		Assertions.assertFalse(Files.exists(dir.resolve("results.txt.new")));
	}

	@Test
	public void theResultsFileIsNotLostWhenItCannotBeReplacedAfterTheUpload() throws IOException {
		batchAnswer = lines -> "1: OK. Alpha vs Bravo added to queue\n2: ERROR. Try again later\n";
		writeResults(2);
		List<String> before = Files.readAllLines(resultsFile());

		int attempts = uploadWithFailingMoves(ResultsUpload.MAX_FILE_ATTEMPTS);

		Assertions.assertEquals(ResultsUpload.MAX_FILE_ATTEMPTS, attempts);
		Assertions.assertEquals(Collections.singletonList("/UploadedResultsBatch"), paths, "the results were uploaded");
		Assertions.assertEquals(before, Files.readAllLines(resultsFile()));
		Assertions.assertFalse(Files.exists(dir.resolve("results.txt.new")));
	}

	@Test
	public void theUploadEndsNormallyWhenTheResultsFileCannotBeDeleted() throws IOException {
		batchAnswer = lines -> allOk(lines.size());
		writeResults(2);
		List<String> before = Files.readAllLines(resultsFile());
		int[] attempts = new int[1];

		new ResultsUpload(GAME, defaultProperties(), "1.14.1") {
			@Override
			void deleteFile(File file) throws IOException {
				attempts[0]++;
				throw new IOException("the file is locked");
			}
		}.uploadResults();

		Assertions.assertEquals(ResultsUpload.MAX_FILE_ATTEMPTS, attempts[0]);
		Assertions.assertEquals(before, Files.readAllLines(resultsFile()));
		Assertions.assertFalse(Files.exists(dir.resolve("results.txt.new")));
	}

	@Test
	public void theKeptResultsAreNotDeletedWhenTheResultsFileIsGone() throws IOException {
		batchAnswer = lines -> "1: OK. Alpha vs Bravo added to queue\n2: ERROR. Try again later\n";
		writeResults(2);

		new ResultsUpload(GAME, defaultProperties(), "1.14.1") {
			@Override
			void moveFile(File from, File to) throws IOException {
				Files.deleteIfExists(to.toPath()); // as on a file system that cannot replace a file in one step
				throw new IOException("the file cannot be renamed");
			}
		}.uploadResults();

		Assertions.assertEquals(kept(1), Files.readAllLines(dir.resolve("results.txt.new")));
	}

	@Test
	public void theResultsFileIsReplacedWhenItIsOnlyLockedForAMoment() throws IOException {
		batchAnswer = lines -> "1: OK. Alpha vs Bravo added to queue\n2: ERROR. Try again later\n";
		writeResults(2);

		Assertions.assertEquals(2, uploadWithFailingMoves(1));

		Assertions.assertEquals(kept(1), Files.readAllLines(resultsFile()));
	}

	/** Uploads the results where the first attempts to replace the results file fail, and returns the attempts made. */
	private int uploadWithFailingMoves(int failures) throws IOException {
		int[] attempts = new int[1];
		new ResultsUpload(GAME, defaultProperties(), "1.14.1") {
			@Override
			void moveFile(File from, File to) throws IOException {
				Assertions.assertTrue(to.exists(), "the results file is there until it is replaced");
				if (++attempts[0] <= failures) {
					throw new IOException("the file is locked");
				}
				super.moveFile(from, to);
			}
		}.uploadResults();
		return attempts[0];
	}

	@Test
	public void noOtherFileIsLeftWhenTheUploadIsAborted() throws IOException {
		for (String property : new String[] {"BATTLESNUMFILE", "PRIORITYBATTLESFILE"}) {
			writeResults(1);
			Properties properties = defaultProperties();
			properties.setProperty(property, dir.toString()); // a directory cannot be written

			upload(properties);

			Assertions.assertEquals(Collections.emptyList(), paths, property);
			Assertions.assertEquals(battle(0), Files.readAllLines(resultsFile()), property);
			Assertions.assertFalse(Files.exists(dir.resolve("results.txt.new")), property);
		}
	}

	@Test
	public void noOtherFileIsLeftBesideTheResultsFile() throws IOException {
		batchAnswer = lines -> "1: OK. Alpha vs Bravo added to queue\n2: ERROR. Try again later\n";
		writeResults(2);

		upload(defaultProperties());

		Assertions.assertEquals(kept(1), Files.readAllLines(resultsFile()));
		Assertions.assertFalse(Files.exists(dir.resolve("results.txt.new")));
	}

	@Test
	public void blankLinesInTheResultsFileAreIgnored() throws IOException {
		batchAnswer = lines -> allOk(lines.size());
		List<String> battle = battle(0);
		Files.write(resultsFile(), Arrays.asList("", battle.get(0), "", battle.get(1), battle.get(2), ""));

		Assertions.assertFalse(outputOf(defaultProperties()).contains("damaged"));
		Assertions.assertEquals(1, bodies.get(0).size());
	}

	@Test
	public void theNextBatchIsSentAfterTheServerTookTheResultsOfAFailedBatch() throws IOException {
		// The first batch is too much for the server, but not the second
		batchAnswer = lines -> {
			if (lines.size() == ResultsUpload.MAX_BATCH_SIZE) {
				throw new IllegalStateException("the server failed");
			}
			return allOk(lines.size());
		};
		writeResults(ResultsUpload.MAX_BATCH_SIZE + 2);

		upload(defaultProperties());

		Assertions.assertEquals(ResultsUpload.MAX_BATCH_SIZE, Collections.frequency(paths, "/UploadedResults"));
		Assertions.assertEquals("/UploadedResultsBatch", paths.get(paths.size() - 1));
		Assertions.assertEquals(2, bodies.get(bodies.size() - 1).size());
		Assertions.assertFalse(Files.exists(resultsFile()), "all results were uploaded");
	}

	@Test
	public void aBatchWaitsLongerThanTheReadTimeoutOfTheConnection() throws Exception {
		batchAnswer = lines -> {
			try {
				Thread.sleep(1000);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
			return allOk(lines.size());
		};
		writeResults(2);

		Field readTimeout = FileTransfer.class.getDeclaredField("readTimeout");
		readTimeout.setAccessible(true);
		int before = readTimeout.getInt(null);
		readTimeout.setInt(null, 100);
		try {
			upload(defaultProperties());
		} finally {
			readTimeout.setInt(null, before);
		}

		Assertions.assertEquals(Collections.singletonList("/UploadedResultsBatch"), paths);
		Assertions.assertFalse(Files.exists(resultsFile()), "all results were uploaded");
	}

	@Test
	public void theReadTimeoutOfABatchIsAtLeastAMinute() {
		Assertions.assertEquals(ResultsUpload.MIN_BATCH_READ_TIMEOUT, ResultsUpload.batchReadTimeout(10000));
		Assertions.assertEquals(120000, ResultsUpload.batchReadTimeout(120000));
		Assertions.assertEquals(0, ResultsUpload.batchReadTimeout(0), "no timeout is kept");
	}

	@Test
	public void aDamagedBattleIsSkipped() throws IOException {
		batchAnswer = lines -> allOk(lines.size());
		List<String> lines = new ArrayList<String>(battle(0));
		lines.addAll(Arrays.asList(GAME + ",35,800x600", "Alpha 1.0,600", "Bravo 2.0,400,200,15"));
		lines.addAll(battle(2));
		Files.write(resultsFile(), lines);

		upload(defaultProperties());

		Assertions.assertEquals(2, bodies.get(0).size());
		Assertions.assertTrue(bodies.get(0).get(1).contains("&time=1000002&"), bodies.get(0).get(1));
		Assertions.assertFalse(Files.exists(resultsFile()), "the other battles were uploaded");
	}

	@Test
	public void theRobotsAfterADamagedHeaderAreNotUploadedWithTheBattleBefore() throws IOException {
		batchAnswer = lines -> allOk(lines.size());
		List<String> lines = new ArrayList<String>(battle(0));
		lines.addAll(Arrays.asList("robor", "Charlie 1.0,600,300,20", "Delta 2.0,400,200,15"));
		lines.addAll(Arrays.asList(battle(1).get(0), "Charlie 1.0,600,300,20")); // the second robot is missing
		lines.addAll(battle(2));
		Files.write(resultsFile(), lines);

		upload(defaultProperties());

		Assertions.assertEquals(2, bodies.get(0).size(), bodies.get(0).toString());
		Assertions.assertTrue(bodies.get(0).get(0).contains("&time=1000000&"), bodies.get(0).get(0));
		Assertions.assertTrue(bodies.get(0).get(1).contains("&time=1000002&"), bodies.get(0).get(1));
		Assertions.assertFalse(bodies.get(0).toString().contains("Charlie"), bodies.get(0).toString());
	}

	@Test
	public void aBattleOnlyForACompetitionByCodeSizeIsKeptWhenACodeSizeIsUnknown() throws IOException {
		batchAnswer = lines -> allOk(lines.size());
		List<String> robots = Arrays.asList("Alpha 1.0,600,300,20", "Unknown 1.0,400,200,15");
		List<String> lines = new ArrayList<String>();
		for (int i = 0; i < 2; i++) {
			lines.add(GAME + ",35,800x600,tester," + (System.currentTimeMillis() - i) + ",MICRO");
			lines.addAll(robots);
		}
		List<String> withOld = new ArrayList<String>(lines);
		withOld.add(GAME + ",35,800x600,tester,1000000,MICRO"); // too old for the server, so it is discarded
		withOld.addAll(robots);
		Files.write(resultsFile(), withOld);

		String output = outputOf(withRelatedCompetitions(defaultProperties()));

		Assertions.assertEquals(Collections.emptyList(), paths);
		Assertions.assertEquals(lines, Files.readAllLines(resultsFile()));
		Assertions.assertEquals(output.indexOf("The code size of"), output.lastIndexOf("The code size of"),
				"a robot is only named once: " + output);
	}

	@Test
	public void anUnknownCodeSizeIsNotToldWithoutCompetitionsByCodeSize() throws IOException {
		batchAnswer = lines -> allOk(lines.size());
		writeResults(1);
		Properties properties = withRelatedCompetitions(defaultProperties());
		properties.remove("MINIBOTS");
		properties.remove("MICROBOTS");
		Files.write(dir.resolve("codesize.txt"), Collections.<String>emptyList());

		Assertions.assertFalse(outputOf(properties).contains("The code size of"));
	}

	@Test
	public void onlyTheResultsAfterAnAcceptedBatchAreUploadedOneAtATime() throws IOException {
		// The first batch is accepted, and the second is not handled. The status is read before the answer is made,
		// so the first answer sets the status of the second.
		batchAnswer = lines -> {
			batchStatus = 404;
			return allOk(lines.size());
		};
		writeResults(ResultsUpload.MAX_BATCH_SIZE + 2);

		upload(defaultProperties());

		Assertions.assertEquals(Arrays.asList("/UploadedResultsBatch", "/UploadedResultsBatch", "/UploadedResults",
				"/UploadedResults"), paths);
		Assertions.assertTrue(bodies.get(2).get(0).contains("&time=" + (1000000 + ResultsUpload.MAX_BATCH_SIZE) + "&"),
				bodies.get(2).get(0));
		Assertions.assertTrue(bodies.get(3).get(0).contains("&time=" + (1000000 + ResultsUpload.MAX_BATCH_SIZE + 1) + "&"),
				bodies.get(3).get(0));
		Assertions.assertFalse(Files.exists(resultsFile()), "all results were uploaded");
	}

	@Test
	public void aBattleWithARobotOfUnknownCodeSizeIsOnlyUploadedToTheGeneralCompetition() throws IOException {
		batchAnswer = lines -> allOk(lines.size());
		Files.write(resultsFile(), Arrays.asList(GAME + ",35,800x600,tester,1000000,GENERAL", "Alpha 1.0,600,300,20",
				"Unknown 1.0,400,200,15"));

		String output = outputOf(withRelatedCompetitions(defaultProperties()));

		Assertions.assertTrue(output.contains("The code size of Unknown 1.0 is unknown"), output);
		Assertions.assertEquals(1, bodies.get(0).size());
		Assertions.assertTrue(bodies.get(0).get(0).startsWith("game=" + GAME + "&"), bodies.get(0).get(0));
		Assertions.assertFalse(Files.exists(resultsFile()), "the battle was uploaded");
	}

	@Test
	public void aRefusedResultIsKeptAlsoWhenItsAnswerContainsOk() throws IOException {
		batchAnswer = lines -> "1: OK. OKBot vs Bravo added to queue\n2: ERROR. OKBot vs Bravo could not be added\n"
				+ "1767052800000: a line that is not an answer\n";
		writeResults(2);

		upload(defaultProperties());

		Assertions.assertEquals(kept(1), Files.readAllLines(resultsFile()));
	}

	@Test
	public void aResultRefusedInAnUploadOfOneResultIsKept() throws IOException {
		batchAnswer = null;
		singleAnswer = line -> line.contains("&time=1000001&") ? "ERROR. OKBot vs Bravo could not be added"
				: "OK. Added to queue";
		writeResults(3);

		upload(defaultProperties());

		Assertions.assertEquals(kept(1), Files.readAllLines(resultsFile()));
	}

	@Test
	public void aPriorityBattleWithOkInARobotNameIsNoAnswerInAnUploadOfOneResult() throws IOException {
		batchAnswer = null;
		singleAnswer = line -> "[OKBot_1.0,Bravo_2.0]\nERROR. Try again later";
		writeResults(1);

		upload(defaultProperties());

		Assertions.assertEquals(kept(0), Files.readAllLines(resultsFile()));
		Assertions.assertEquals(Collections.singletonList("OKBot 1.0,Bravo 2.0,SERVER"),
				Files.readAllLines(dir.resolve("priority.txt")));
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

	/** Uploads the results, and returns what the client printed. */
	private String outputOf(Properties properties) {
		PrintStream stdout = System.out;
		ByteArrayOutputStream output = new ByteArrayOutputStream();
		System.setOut(new PrintStream(output, true));
		try {
			upload(properties);
		} finally {
			System.setOut(stdout);
		}
		return output.toString();
	}

	private Properties withRelatedCompetitions(Properties properties) throws IOException {
		Files.write(dir.resolve("codesize.txt"), Arrays.asList("Alpha_1.0=100", "Bravo_2.0=100"));
		properties.setProperty("CODESIZEFILE", dir.resolve("codesize.txt").toString());
		properties.setProperty("MINIBOTS", "minirumble");
		properties.setProperty("MICROBOTS", "microrumble");
		return properties;
	}

	private Properties defaultProperties() throws IOException {
		Properties properties = new Properties();
		properties.setProperty("OUTPUT", resultsFile().toString());
		properties.setProperty("RESULTSURL", url("/UploadedResults"));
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

	/** The lines of the given battles in the results file, when they are kept to be uploaded again to the game. */
	private static List<String> kept(int... indexes) {
		List<String> lines = new ArrayList<String>();
		for (int i : indexes) {
			List<String> battle = battle(i);
			lines.add(battle.get(0) + ",RETRY=" + GAME);
			lines.addAll(battle.subList(1, 3));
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
