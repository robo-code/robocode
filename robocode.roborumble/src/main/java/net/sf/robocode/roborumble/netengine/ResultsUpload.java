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
					results.add(match);
					results.add(bot1);
					results.add(bot2);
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

	/**
	 * Uploads the results in batches if the server can take them, or else one at a time, and marks the uploads
	 * that failed.
	 */
	private void send(List<Upload> uploads, Vector<String> results, PrintStream battlesnum,
			PrintStream prioritybattles) {
		int next = 0;
		String batchUrl = batchResultsUrl(resultsurl);

		if (batchUrl != null) {
			while (next < uploads.size()) {
				List<Upload> batch = uploads.subList(next, Math.min(next + MAX_BATCH_SIZE, uploads.size()));

				if (!sendBatch(batchUrl, batch, results, prioritybattles)) {
					System.out.println("The server cannot take several results at once. Uploading them one at a time.");
					break;
				}
				next += batch.size();
			}
		}
		for (; next < uploads.size(); next++) {
			Upload upload = uploads.get(next);

			if (!senddata(upload.game, upload.data, results, upload.battle, battlesnum, prioritybattles)) {
				upload.failed = true;
				printUnableToUpload(results, upload.battle);
			}
		}
	}

	/**
	 * Uploads several results in one request, one result per line.
	 *
	 * @return false if the server did not handle the batch, e.g. as it has no batch upload, so the results must be
	 * uploaded one at a time; true otherwise, where the results that were not uploaded are marked as failed, e.g.
	 * on a temporary error of the server.
	 */
	private boolean sendBatch(String batchUrl, List<Upload> batch, Vector<String> results,
			PrintStream prioritybattles) {
		boolean[] uploaded = new boolean[batch.size()];
		BufferedReader reader = null;

		try {
			System.out.println("Uploading " + batch.size() + " results to " + batchUrl + " as " + user);
			URLConnection conn = FileTransfer.openOutputURLConnection(new URL(batchUrl));

			conn.setReadTimeout(Math.max(conn.getReadTimeout(), MIN_BATCH_READ_TIMEOUT));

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
						return false;
					}
				}
			}

			reader = new BufferedReader(new InputStreamReader(FileTransfer.getInputStream(conn), StandardCharsets.UTF_8));
			String line;
			boolean answered = false;

			while ((line = reader.readLine()) != null) {
				Matcher answer = BATCH_ANSWER.matcher(line);

				if (answer.matches()) {
					int n = Integer.parseInt(answer.group(1));

					answered = true;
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
				return false;
			}
		} catch (IOException e) {
			System.out.println(e);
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
				printUnableToUpload(results, batch.get(i).battle);
			}
		}
		return true;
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

	private static void printUnableToUpload(Vector<String> results, int battle) {
		System.out.println("Unable to upload results " + results.get(battle * 3) + " " + results.get(battle * 3 + 1)
				+ " " + results.get(battle * 3 + 2));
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
