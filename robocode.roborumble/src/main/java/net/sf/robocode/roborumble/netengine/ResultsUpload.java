/*
 * Copyright (c) 2001-2026 Mathew A. Nelson and Robocode contributors
 * All rights reserved. This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License v1.0
 * which accompanies this distribution, and is available at
 * https://robocode.sourceforge.io/license/epl-v10.html
 */
package net.sf.robocode.roborumble.netengine;


import net.sf.robocode.roborumble.battlesengine.CompetitionsSelector;
import static net.sf.robocode.roborumble.util.PropertiesUtil.getProperties;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLConnection;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.Vector;
import java.util.regex.Matcher;
import java.util.regex.Pattern;


/**
 * Class used for uploading results to a server.
 * Controlled by properties files.
 *
 * @author Albert Perez (original)
 * @author Flemming N. Larsen (contributor)
 * @author Pavel Savara (contributor)
 * @author Robert D. Maupin (contributor)
 */
public class ResultsUpload {

	/** The most results the server takes in one batch upload. */
	static final int MAX_BATCH_SIZE = 100;

	/**
	 * The least time to wait for the answer to a batch upload, in milliseconds. It is longer than the 30 seconds the
	 * proxy of LiteRumble waits, as the results a lost answer was for are uploaded again.
	 */
	static final int MIN_BATCH_READ_TIMEOUT = 60000;

	/** How many times to try to update the results file, and the time between, in milliseconds. */
	static final int MAX_FILE_ATTEMPTS = 5;
	private static final int FILE_ATTEMPT_DELAY = 200;

	/** The server refuses battles older than 24 hours, in milliseconds. */
	private static final long MAX_AGE = 24 * 60 * 60 * 1000L;

	private static final String SINGLE_UPLOAD_PATH = "/UploadedResults";

	/** The answer for the n-th result in a batch, e.g. "2: OK. Bot1 vs Bot2 added to queue". */
	private static final Pattern BATCH_ANSWER = Pattern.compile("^(\\d{1,9}): (.*)$");

	/**
	 * Setting in the header of a battle in the results file, which tells the one competition to upload it to again,
	 * e.g. "RETRY=minirumble", when it could not be uploaded to that competition.
	 */
	static final String RETRY = "RETRY";

	private final String client;
	private final String resultsfile;
	private final String resultsurl;
	private final String game;
	private final String user;
	private final String sizesfile;
	private final String minibots;
	private final String microbots;
	private final String nanobots;
	private final CompetitionsSelector size;
	private final String battlesnumfile;
	private final String priority;
	private final String teams;
	private final String melee;

	public ResultsUpload(String game, Properties parameters, String clientVersion) {

		resultsfile = parameters.getProperty("OUTPUT", "");
		resultsurl = parameters.getProperty("RESULTSURL", "");
		user = parameters.getProperty("USER", "");
		this.game = game;
		String botsrepository = parameters.getProperty("BOTSREP", "");

		sizesfile = parameters.getProperty("CODESIZEFILE", "");
		minibots = parameters.getProperty("MINIBOTS", "");
		microbots = parameters.getProperty("MICROBOTS", "");
		nanobots = parameters.getProperty("NANOBOTS", "");
		battlesnumfile = parameters.getProperty("BATTLESNUMFILE", "");
		priority = parameters.getProperty("PRIORITYBATTLESFILE", "");
		client = clientVersion;
		teams = parameters.getProperty("TEAMS", "NOT");
		melee = parameters.getProperty("MELEE", "NOT");

		// Open competitions selector
		size = new CompetitionsSelector(sizesfile, botsrepository);
	}

	public void uploadResults() {

		boolean errorsfound = false;

		// Read the results file

		Vector<String> results = new Vector<String>();
		String match = "";
		String bot1 = "";
		String bot2;
		// The next line to expect: 0 = first robot, 1 = second robot, 2 = the header of a battle
		int status = 2;
		BufferedReader br = null;

		try {
			FileReader fr = new FileReader(resultsfile);

			br = new BufferedReader(fr);
			String record;

			while ((record = br.readLine()) != null) {
				if (record.trim().length() == 0) {
					continue;
				}
				if (record.startsWith(game + ",")) {
					if (status != 2) {
						printDamaged(match + (status == 1 ? " " + bot1 : ""));
					}
					match = record;
					status = 0;
				} else if (status == 0) {
					bot1 = record;
					status = 1;
				} else if (status == 1) {
					bot2 = record;
					if (isComplete(match, bot1, bot2)) {
						results.add(match);
						results.add(bot1);
						results.add(bot2);
					} else {
						printDamaged(match + " " + bot1 + " " + bot2);
					}
					status = 2;
				} else {
					// The header of these robots is missing or damaged
					printDamaged(record);
				}
			}
			if (status != 2) {
				printDamaged(match + (status == 1 ? " " + bot1 : ""));
			}
		} catch (IOException e) {
			System.out.println("Can't open result file for upload");
			return;
		} finally {
			if (br != null) {
				try {
					br.close();
				} catch (IOException ignored) {}
			}
		}

		// Open the file to put the unuploaded results. It is beside the results file, so it can replace it in one step
		File keptfile = new File(resultsfile + ".new");
		PrintStream outtxt;

		try {
			outtxt = openKeptFile(keptfile);
		} catch (IOException e) {
			System.out.println("Not able to open output file ... Aborting");
			System.out.println(e);
			return;
		}

		// Open the file to put the battles number for each participant
		PrintStream battlesnum;

		try {
			battlesnum = new PrintStream(new BufferedOutputStream(new FileOutputStream(battlesnumfile)), false);
		} catch (IOException e) {
			System.out.println("Not able to open battles number file ... Aborting");
			System.out.println(e);

			outtxt.close();
			deleteKeptFile(keptfile);
			return;
		}

		// Open the file to put the battles which have priority
		PrintStream prioritybattles;

		try {
			prioritybattles = new PrintStream(new BufferedOutputStream(new FileOutputStream(priority)), false);
		} catch (IOException e) {
			System.out.println("Not able to open priorities file ... Aborting");
			System.out.println(e);

			outtxt.close();
			deleteKeptFile(keptfile);
			battlesnum.close();
			return;
		}

		// Post the results

		List<Upload> uploads = new ArrayList<Upload>();
		Set<Integer> kept = new TreeSet<Integer>();
		Set<String> unknownSizes = new HashSet<String>();

		for (int i = 0; i < results.size() / 3; i++) {

			// Create the parameters String
			String[] header = results.get(i * 3).split(",");
			String[] first = results.get(i * 3 + 1).split(",");
			String[] second = results.get(i * 3 + 2).split(",");

			// find the match mode
			String matchtype = "GENERAL";

			if (header.length >= 6) {
				matchtype = header[5];
			}

			// if the match mode was general, then send the results to all competitions (assuming codesize is used).
			// if its not, then send results only to smaller size competitions

			final String commonData = "&version=1" + (hasSetting(header, "CLEARDATA=YES") ? "&cleardata=YES" : "") + "&client=" + client + "&teams=" + teams + "&melee=" + melee
					+ "&rounds=" + header[1] + "&field=" + header[2] + "&user=" + user + "&time=" + header[4] + "&fname="
					+ first[0] + "&fscore=" + first[1] + "&fbulletd=" + first[2] + "&fsurvival=" + first[3] + "&sname="
					+ second[0] + "&sscore=" + second[1] + "&sbulletd=" + second[2] + "&ssurvival=" + second[3]
					+ (hasSetting(header, "HIDENAMES=YES") ? "&hidenames=YES" : "");

			String retry = getSetting(header, RETRY);

			if (retry != null) {
				uploads.add(new Upload(retry, "game=" + retry + commonData, i));
				continue;
			}

			boolean general = matchtype.equals("GENERAL") || matchtype.equals("SERVER");

			if (general) {
				uploads.add(new Upload(game, "game=" + game + commonData, i));
			}

			// upload also related competitions
			boolean useSizes = sizesfile.length() != 0;
			boolean mini = useSizes && minibots.length() != 0 && !matchtype.equals("NANO") && !matchtype.equals("MICRO");
			boolean micro = useSizes && microbots.length() != 0 && !matchtype.equals("NANO");
			boolean nano = useSizes && nanobots.length() != 0;

			if (mini || micro || nano) {
				boolean firstKnown = isCodeSizeKnown(first[0], unknownSizes);
				boolean secondKnown = isCodeSizeKnown(second[0], unknownSizes);

				if (!firstKnown || !secondKnown) {
					if (!general) {
						// The battle is only for the competitions by code size, so keep it in case the code size gets known
						if (isTooOld(header[4], System.currentTimeMillis())) {
							System.out.println("Discarding a battle older than 24 hours: " + results.get(i * 3) + " "
									+ results.get(i * 3 + 1) + " " + results.get(i * 3 + 2));
						} else {
							kept.add(i);
						}
					}
					continue;
				}
				if (mini && size.checkCompetitorsForSize(first[0], second[0], 1500)) {
					uploads.add(new Upload(minibots, "game=" + minibots + commonData, i));
				}
				if (micro && size.checkCompetitorsForSize(first[0], second[0], 750)) {
					uploads.add(new Upload(microbots, "game=" + microbots + commonData, i));
				}
				if (nano && size.checkCompetitorsForSize(first[0], second[0], 250)) {
					uploads.add(new Upload(nanobots, "game=" + nanobots + commonData, i));
				}
			}
		}

		send(uploads, results, battlesnum, prioritybattles);

		// A battle is saved for each competition it could not be uploaded to, to be uploaded again only to that one
		for (Upload upload : uploads) {
			if (upload.failed) {
				int i = upload.battle;

				outtxt.println(retryHeader(results.get(i * 3), upload.game));
				outtxt.println(results.get(i * 3 + 1));
				outtxt.println(results.get(i * 3 + 2));
				errorsfound = true;
				System.out.println("Unable to upload results to " + upload.game + ": " + results.get(i * 3) + " "
						+ results.get(i * 3 + 1) + " " + results.get(i * 3 + 2));
			}
		}

		// A battle that was not uploaded to any competition is saved as it is
		for (int i : kept) {
			outtxt.println(results.get(i * 3));
			outtxt.println(results.get(i * 3 + 1));
			outtxt.println(results.get(i * 3 + 2));
			errorsfound = true;
		}

		// close files
		boolean written = !outtxt.checkError(); // also flushes
		outtxt.close();
		battlesnum.close();
		prioritybattles.close();

		// Replace the results file with the results to upload again, or delete it if there are none
		try {
			if (errorsfound) {
				if (!written) {
					throw new IOException("Not able to write " + keptfile);
				}
			}
			updateResultsFile(errorsfound ? keptfile : null);
		} catch (IOException e) {
			System.out.println("Unable to update the results file, so all its results are uploaded again next time.");
			System.out.println(e);
		} finally {
			if (errorsfound && !new File(resultsfile).exists()) {
				System.out.println("The results to upload again are in " + keptfile);
			} else {
				deleteKeptFile(keptfile);
			}
		}
	}

	/** Opens the file for the results that are kept for the next upload. */
	PrintStream openKeptFile(File file) throws IOException {
		return new PrintStream(new BufferedOutputStream(new FileOutputStream(file)), false);
	}

	private static void deleteKeptFile(File file) {
		if (file.exists() && !file.delete()) {
			System.out.println("Unable to delete " + file);
		}
	}

	/**
	 * Replaces the results file with another file, or deletes it if the other file is null. Tries a few times, as another
	 * program, e.g. a virus scanner on Windows, can hold the file for a moment.
	 */
	private void updateResultsFile(File newfile) throws IOException {
		for (int attempt = 1;; attempt++) {
			try {
				if (newfile != null) {
					moveFile(newfile, new File(resultsfile));
				} else {
					deleteFile(new File(resultsfile));
				}
				return;
			} catch (IOException e) {
				if (attempt == MAX_FILE_ATTEMPTS) {
					throw e;
				}
				try {
					Thread.sleep(FILE_ATTEMPT_DELAY);
				} catch (InterruptedException interrupted) {
					Thread.currentThread().interrupt();
					throw e;
				}
			}
		}
	}

	void deleteFile(File file) throws IOException {
		Files.deleteIfExists(file.toPath());
	}

	/**
	 * Replaces a file with another in the same directory in one step, so the old file is still there if it fails. Only
	 * a file system that cannot do that deletes the old file first.
	 */
	void moveFile(File from, File to) throws IOException {
		try {
			Files.move(from.toPath(), to.toPath(), StandardCopyOption.ATOMIC_MOVE);
		} catch (AtomicMoveNotSupportedException e) {
			Files.move(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING);
		}
	}

	/** A result to upload to one competition. */
	static final class Upload {
		final String game;
		final String data;
		/** The index of the battle in the results file. */
		final int battle;
		boolean failed;

		Upload(String game, String data, int battle) {
			this.game = game;
			this.data = data;
			this.battle = battle;
		}
	}

	/**
	 * Returns the URL for uploading several results in one request, which is the results URL with "Batch" added,
	 * or null if the results URL is not one of a LiteRumble server.
	 */
	static String batchResultsUrl(String resultsUrl) {
		return resultsUrl.endsWith(SINGLE_UPLOAD_PATH) ? resultsUrl + "Batch" : null;
	}

	/**
	 * Returns the header of a battle in the results file with the competition to upload it to again. A header
	 * from an earlier version of the client gets the match type first, as the settings come after it.
	 */
	static String retryHeader(String headerLine, String game) {
		String[] header = headerLine.split(",");

		if (getSetting(header, RETRY) != null) {
			return headerLine;
		}
		return headerLine + (header.length < 6 ? ",GENERAL" : "") + "," + RETRY + "=" + game;
	}

	/** What became of a batch upload. */
	enum BatchResult {
		/** The server answered the results, and the ones it did not take are marked as failed. */
		HANDLED,
		/** The server did not handle the batch, e.g. as it has no batch upload. */
		NOT_HANDLED,
		/** A temporary error, e.g. 500 or a timeout, where the results that were not answered are marked as failed. */
		FAILED
	}

	/**
	 * Uploads the results in batches if the server can take them, or else one at a time, and marks the uploads
	 * that failed. After a temporary error of a batch upload, the first result it did not take is uploaded on its own.
	 * If the server answers it, also when it refuses the result, the rest of that batch is uploaded one at a time before
	 * the next batch, and if not, all the remaining results are kept for the next upload.
	 */
	private void send(List<Upload> uploads, Vector<String> results, PrintStream battlesnum,
			PrintStream prioritybattles) {
		String batchUrl = batchResultsUrl(resultsurl);

		if (batchUrl == null) {
			sendOneAtATime(uploads, results, battlesnum, prioritybattles);
			return;
		}

		for (int next = 0; next < uploads.size(); next += MAX_BATCH_SIZE) {
			int end = Math.min(next + MAX_BATCH_SIZE, uploads.size());
			List<Upload> batch = uploads.subList(next, end);
			BatchResult result = sendBatch(batchUrl, batch, results, prioritybattles);

			if (result == BatchResult.NOT_HANDLED) {
				System.out.println("The server cannot take several results at once. Uploading them one at a time.");
				sendOneAtATime(uploads.subList(next, uploads.size()), results, battlesnum, prioritybattles);
				return;
			}
			if (result == BatchResult.FAILED) {
				List<Upload> failed = new ArrayList<Upload>();

				for (Upload upload : batch) {
					if (upload.failed) {
						failed.add(upload);
					}
				}
				if (failed.isEmpty()) {
					continue;
				}
				if (!sendOne(failed.get(0), results, battlesnum, prioritybattles)) {
					System.out.println("The server cannot take the results now. Keeping them for the next upload.");
					for (Upload upload : uploads.subList(end, uploads.size())) {
						upload.failed = true;
					}
					return;
				}
				System.out.println("The server answered a result on its own. Uploading the rest of the batch one at a time.");
				sendOneAtATime(failed.subList(1, failed.size()), results, battlesnum, prioritybattles);
			}
		}
	}

	/** Uploads the results one at a time, and marks whether each of them failed. */
	private void sendOneAtATime(List<Upload> uploads, Vector<String> results, PrintStream battlesnum,
			PrintStream prioritybattles) {
		for (Upload upload : uploads) {
			sendOne(upload, results, battlesnum, prioritybattles);
		}
	}

	/** Uploads one result, marks whether it failed, and returns whether the server answered, also with a refusal. */
	private boolean sendOne(Upload upload, Vector<String> results, PrintStream battlesnum,
			PrintStream prioritybattles) {
		upload.failed = true;
		try {
			upload.failed = !senddata(upload.game, upload.data, results, upload.battle, battlesnum, prioritybattles);
			return true;
		} catch (IOException e) {
			System.out.println(e);
			return false;
		}
	}

	/**
	 * Uploads several results in one request, one result per line, and marks the results that were not uploaded as
	 * failed, unless the server did not handle the batch.
	 */
	private BatchResult sendBatch(String batchUrl, List<Upload> batch, Vector<String> results,
			PrintStream prioritybattles) {
		boolean[] uploaded = new boolean[batch.size()];
		BatchResult result = BatchResult.HANDLED;
		BufferedReader reader = null;

		try {
			System.out.println("Uploading " + batch.size() + " results to " + batchUrl + " as " + user);

			StringBuilder lines = new StringBuilder();

			for (Upload upload : batch) {
				lines.append(upload.data).append('\n');
			}
			byte[] body = lines.toString().getBytes(StandardCharsets.UTF_8);
			URLConnection conn = FileTransfer.openOutputURLConnection(new URL(batchUrl));

			conn.setReadTimeout(batchReadTimeout(conn.getReadTimeout()));

			if (conn instanceof HttpURLConnection) {
				// A redirect means that the server does not have the batch upload at this URL
				((HttpURLConnection) conn).setInstanceFollowRedirects(false);
				// Java sends a request again by itself when the connection is reset, but not with a fixed length
				((HttpURLConnection) conn).setFixedLengthStreamingMode(body.length);
			}

			OutputStream out = FileTransfer.getOutputStream(conn);
			try {
				out.write(body);
			} finally {
				out.close();
			}

			if (conn instanceof HttpURLConnection) {
				int status = ((HttpURLConnection) conn).getResponseCode();

				if (status != HttpURLConnection.HTTP_OK) {
					System.out.println("The server answered the batch upload with HTTP status " + status);
					((HttpURLConnection) conn).disconnect(); // the answer is not read

					if (isNotHandled(status)) {
						return BatchResult.NOT_HANDLED;
					}
					result = BatchResult.FAILED;
				}
			}

			if (result == BatchResult.HANDLED) {
				reader = new BufferedReader(new InputStreamReader(FileTransfer.getInputStream(conn), StandardCharsets.UTF_8));
				String line;
				boolean answered = false;

				while ((line = reader.readLine()) != null) {
					Matcher answer = BATCH_ANSWER.matcher(line);

					if (answer.matches()) {
						int n = Integer.parseInt(answer.group(1));

						answered = true;
						// An answer starting with OK, e.g. a full queue or a repeated result, means: do not send it again
						if (n >= 1 && n <= batch.size() && answer.group(2).startsWith("OK")) {
							uploaded[n - 1] = true;
						}
						System.out.println(line);
					} else if (isPriorityBattle(line)) {
						savePriorityBattle(line, prioritybattles);
					} else {
						System.out.println(line);
					}
				}
				if (!answered) {
					// The server took the request, but did not answer the results, so it has no batch upload
					return BatchResult.NOT_HANDLED;
				}
			}
		} catch (IOException e) {
			System.out.println(e);
			result = BatchResult.FAILED;
		} finally {
			if (reader != null) {
				try {
					reader.close();
				} catch (IOException ignored) {}
			}
		}

		for (int i = 0; i < batch.size(); i++) {
			if (!uploaded[i]) {
				batch.get(i).failed = true;
			}
		}
		return result;
	}

	/**
	 * Returns the read timeout of a batch upload, which is at least {@link #MIN_BATCH_READ_TIMEOUT}, given the read
	 * timeout of the connection. A read timeout of 0 means no timeout, and is kept.
	 */
	static int batchReadTimeout(int readTimeout) {
		return readTimeout == 0 ? 0 : Math.max(readTimeout, MIN_BATCH_READ_TIMEOUT);
	}

	/**
	 * Returns whether an HTTP status of a batch upload means that the server did not handle the batch, e.g. as it
	 * has no batch upload, as opposed to a temporary error, e.g. 408 Request Timeout, 429 Too Many Requests, 500 or
	 * 503, after which the results are kept.
	 */
	static boolean isNotHandled(int status) {
		if (status == HttpURLConnection.HTTP_CLIENT_TIMEOUT || status == 429) {
			return false;
		}
		return (status >= 300 && status < 500) || status == HttpURLConnection.HTTP_NOT_IMPLEMENTED;
	}

	/** Returns whether a line of an answer is a battle the server wants run, e.g. "[Bot1_1.0,Bot2_2.0]". */
	static boolean isPriorityBattle(String line) {
		return line.startsWith("[") && line.endsWith("]");
	}

	/** Saves a battle the server wants run, given as "[Bot1_1.0,Bot2_2.0]". */
	static void savePriorityBattle(String line, PrintStream prioritybattles) {
		line = line.substring(1);
		line = line.substring(0, line.length() - 1);
		String[] items = line.split(",");

		if (items.length < 2) {
			System.out.println(line);
			return;
		}
		String battle = robotName(items[0]) + "," + robotName(items[1]) + "," + "SERVER";

		if (prioritybattles != null) {
			prioritybattles.println(battle);
		}
	}

	/** Returns the name and version of a robot, where the server puts '_' between them, e.g. "Bot_1.0". */
	private static String robotName(String nameAndVersion) {
		int separator = nameAndVersion.lastIndexOf('_');

		return separator < 0
				? nameAndVersion
				: nameAndVersion.substring(0, separator) + " " + nameAndVersion.substring(separator + 1);
	}

	/**
	 * Returns whether a battle in the results file has all the fields an upload needs: the header has the game, rounds,
	 * field size, user and time, and each robot line has the name, score, bullet damage and survival.
	 */
	static boolean isComplete(String header, String first, String second) {
		return header.split(",").length >= 5 && first.split(",").length >= 4 && second.split(",").length >= 4;
	}

	/** Returns whether the server refuses a battle for its age, given its time in the results file. */
	static boolean isTooOld(String time, long now) {
		try {
			return now - Long.parseLong(time) > MAX_AGE;
		} catch (NumberFormatException e) {
			return true; // the server cannot read it either
		}
	}

	private static void printDamaged(String lines) {
		System.out.println("Skipping a damaged battle in the results file: " + lines);
	}

	/**
	 * Returns whether the code size of a robot is known, and tells the first time it is not, e.g. as its JAR file is
	 * missing. Its battles are then not uploaded to the competitions by code size, e.g. the MiniRumble.
	 */
	private boolean isCodeSizeKnown(String bot, Set<String> unknownSizes) {
		if (unknownSizes.contains(bot)) {
			return false;
		}
		if (size.checkCompetitorForSize(bot, Long.MAX_VALUE) == null) {
			unknownSizes.add(bot);
			System.out.println("The code size of " + bot
					+ " is unknown, so its battles are not uploaded to the competitions by code size.");
			return false;
		}
		return true;
	}

	/**
	 * Returns whether a battle's saved header has a setting. Settings come after the match type, and a header
	 * saved by an earlier version of the client has none.
	 */
	static boolean hasSetting(String[] header, String setting) {
		for (int i = 6; i < header.length; i++) {
			if (header[i].equals(setting)) {
				return true;
			}
		}
		return false;
	}

	/** Returns the value of a setting in a battle's saved header, e.g. "minirumble" of "RETRY=minirumble", or null. */
	static String getSetting(String[] header, String name) {
		String prefix = name + "=";

		for (int i = 6; i < header.length; i++) {
			if (header[i].startsWith(prefix)) {
				return header[i].substring(prefix.length());
			}
		}
		return null;
	}

	/**
	 * Uploads one result, and returns whether the server took it.
	 *
	 * @throws IOException if the server did not answer, or answered with an HTTP error.
	 */
	private boolean senddata(String game, String data, Vector<String> results, int i, PrintStream battlesnum, PrintStream prioritybattles) throws IOException {
		boolean ok = false;
		OutputStream out = null;
		OutputStreamWriter outputStreamWriter = null;
		PrintWriter wr = null;
		InputStream in = null;
		InputStreamReader inputStreamReader = null;
		BufferedReader bufferedReader = null;

		try {
			System.out.println("Uploading results to " + resultsurl + " as " + user);
			// Send data
			URLConnection conn = FileTransfer.openOutputURLConnection(new URL(resultsurl));

			out = FileTransfer.getOutputStream(conn);
			outputStreamWriter = new OutputStreamWriter(out);
			wr = new PrintWriter(outputStreamWriter);

			wr.println(data);
			wr.flush();

			// Get the response
			in = FileTransfer.getInputStream(conn);
			inputStreamReader = new InputStreamReader(in); 
			bufferedReader = new BufferedReader(inputStreamReader);

			String line;

			while ((line = bufferedReader.readLine()) != null) {
				if (isPriorityBattle(line)) {
					savePriorityBattle(line, prioritybattles);
				} else if (line.trim().startsWith("OK")) {
					ok = true;
					System.out.println(line);
				} else if (line.indexOf("<") != -1 && line.indexOf(">") != -1) {
					// System.out.println(line);
					// Save the number of battles for the bots into battlesnum !!!!!!!!!!!!!
					String bot1 = results.get(i * 3 + 1);

					bot1 = bot1.substring(0, bot1.indexOf(","));
					String bot2 = results.get(i * 3 + 2);

					bot2 = bot2.substring(0, bot2.indexOf(","));
					line = line.replaceAll("<", "");
					line = line.replaceAll(">", "");
					String[] b = line.split(" ");

					if (b.length == 2) {
						battlesnum.println(game + "," + bot1 + "," + b[0]);
						battlesnum.println(game + "," + bot2 + "," + b[1]);
					}
				} else {
					System.out.println(line);
				}
			}
		} finally {
			if (wr != null) {
				wr.close();
			}
			if (bufferedReader != null) {
				try {
					bufferedReader.close();
				} catch (IOException ignored) {}
			}
		}
		return ok;
	}
}
