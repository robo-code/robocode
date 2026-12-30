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
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Properties;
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
	private final String tempdir;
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
		tempdir = parameters.getProperty("TEMP", "");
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
		int status = 0;
		BufferedReader br = null;

		try {
			FileReader fr = new FileReader(resultsfile);

			br = new BufferedReader(fr);
			String record;

			while ((record = br.readLine()) != null) {
				if (record.indexOf(game) != -1) {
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
						System.out.println("Skipping a damaged battle in the results file: " + match + " " + bot1 + " "
								+ bot2);
					}
				}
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

		// Open the temp file to put the unuploaded results
		PrintStream outtxt;

		try {
			outtxt = new PrintStream(new BufferedOutputStream(new FileOutputStream(tempdir + "results.txt")), false);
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
			battlesnum.close();
			return;
		}

		// Post the results

		List<Upload> uploads = new ArrayList<Upload>();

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

			if (matchtype.equals("GENERAL") || matchtype.equals("SERVER")) {
				uploads.add(new Upload(game, "game=" + game + commonData, i));
			}

			if (sizesfile.length() != 0) { // upload also related competitions
				printUnknownCodeSizes(first[0], second[0]);

				if (minibots.length() != 0 && !matchtype.equals("NANO") && !matchtype.equals("MICRO")
						&& size.checkCompetitorsForSize(first[0], second[0], 1500)) {
					uploads.add(new Upload(minibots, "game=" + minibots + commonData, i));
				}
				if (microbots.length() != 0 && !matchtype.equals("NANO")
						&& size.checkCompetitorsForSize(first[0], second[0], 750)) {
					uploads.add(new Upload(microbots, "game=" + microbots + commonData, i));
				}
				if (nanobots.length() != 0 && size.checkCompetitorsForSize(first[0], second[0], 250)) {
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

		// close files
		outtxt.close();
		battlesnum.close();
		prioritybattles.close();

		// delete results file
		File r = new File(resultsfile);
		boolean b = r.delete();

		if (!b) {
			System.out.println("Unable to delete results file.");
		}

		// copy temp file into results file if there was some error
		if (errorsfound) {
			if (!FileTransfer.copy(tempdir + "results.txt", resultsfile)) {
				System.out.println("Error when copying results errors file.");
			}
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
	 * If the server takes it, the rest are uploaded one at a time, and if not, the rest are kept for the next upload.
	 */
	private void send(List<Upload> uploads, Vector<String> results, PrintStream battlesnum,
			PrintStream prioritybattles) {
		List<Upload> single = uploads;
		String batchUrl = batchResultsUrl(resultsurl);

		if (batchUrl != null) {
			for (int next = 0; next < uploads.size(); next += MAX_BATCH_SIZE) {
				List<Upload> batch = uploads.subList(next, Math.min(next + MAX_BATCH_SIZE, uploads.size()));
				List<Upload> rest = uploads.subList(next + batch.size(), uploads.size());
				BatchResult result = sendBatch(batchUrl, batch, results, prioritybattles);

				if (result == BatchResult.NOT_HANDLED) {
					System.out.println("The server cannot take several results at once. Uploading them one at a time.");
					single = uploads.subList(next, uploads.size());
					break;
				}
				single = Collections.emptyList();

				if (result == BatchResult.FAILED) {
					single = new ArrayList<Upload>();
					for (Upload upload : batch) {
						if (upload.failed) {
							single.add(upload);
						}
					}
					single.addAll(rest);
					if (single.isEmpty()) {
						continue;
					}
					Upload first = single.get(0);

					first.failed = !senddata(first.game, first.data, results, first.battle, battlesnum, prioritybattles);
					if (first.failed) {
						System.out.println("The server cannot take the results now. Keeping them for the next upload.");
						for (Upload upload : single) {
							upload.failed = true;
						}
						return;
					}
					System.out.println("The server took a result on its own. Uploading the rest one at a time.");
					single = single.subList(1, single.size());
					break;
				}
			}
		}
		for (Upload upload : single) {
			upload.failed = !senddata(upload.game, upload.data, results, upload.battle, battlesnum, prioritybattles);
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
			URLConnection conn = FileTransfer.openOutputURLConnection(new URL(batchUrl));

			conn.setReadTimeout(batchReadTimeout(conn.getReadTimeout()));

			if (conn instanceof HttpURLConnection) {
				// A redirect means that the server does not have the batch upload at this URL
				((HttpURLConnection) conn).setInstanceFollowRedirects(false);
			}

			Writer writer = new OutputStreamWriter(FileTransfer.getOutputStream(conn), StandardCharsets.UTF_8);
			try {
				for (Upload upload : batch) {
					writer.write(upload.data);
					writer.write('\n');
				}
			} finally {
				writer.close();
			}

			if (conn instanceof HttpURLConnection) {
				int status = ((HttpURLConnection) conn).getResponseCode();

				if (status != HttpURLConnection.HTTP_OK) {
					System.out.println("The server answered the batch upload with HTTP status " + status);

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

	/**
	 * Tells which robots of a battle have an unknown code size, e.g. as the JAR file is missing, as the battle is then
	 * not uploaded to the related competitions, e.g. the MiniRumble.
	 */
	private void printUnknownCodeSizes(String bot1, String bot2) {
		for (String bot : new String[] {bot1, bot2}) {
			if (size.checkCompetitorForSize(bot, Long.MAX_VALUE) == null) {
				System.out.println("The code size of " + bot + " is unknown, so the battle " + bot1 + " vs " + bot2
						+ " is not uploaded to the competitions by code size.");
			}
		}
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

	/** Uploads one result, and returns whether the server took it. */
	private boolean senddata(String game, String data, Vector<String> results, int i, PrintStream battlesnum, PrintStream prioritybattles) {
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
				} else if (line.indexOf("OK") != -1) {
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
		} catch (IOException e) {
			System.out.println(e);
			ok = false;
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
