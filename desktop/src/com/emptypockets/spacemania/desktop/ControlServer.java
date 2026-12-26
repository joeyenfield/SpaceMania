package com.emptypockets.spacemania.desktop;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Executors;

import com.emptypockets.spacemania.control.GameControl;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

/**
 * Local HTTP control API for a running game. Binds to 127.0.0.1 only and is
 * only started when the game is launched with --control.
 *
 * <pre>
 * GET  /state                      game state as JSON
 * POST /command   (body = text)    run console command(s), returns console output
 * POST /input?move=x,y&shoot=x,y&ms=500   drive the ship (-1..1 per axis)
 * GET  /screenshot                 PNG of the current frame
 * POST /click?x=..&y=..            click at window pixels (origin top left)
 * POST /key?name=ESCAPE            press a key
 * POST /quit                       close the game
 * GET  /help                       this list
 * </pre>
 */
public class ControlServer {
	private final GameControl control;
	private HttpServer server;

	public ControlServer(GameControl control) {
		this.control = control;
	}

	public void start(int port) throws IOException {
		server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 0);
		server.setExecutor(Executors.newFixedThreadPool(4, r -> {
			Thread t = new Thread(r, "control-api");
			t.setDaemon(true);
			return t;
		}));
		server.createContext("/state", ex -> handle(ex, () -> reply(ex, 200, "application/json", control.stateJson())));
		server.createContext("/command", ex -> handle(ex, () -> {
			String cmd = readBody(ex);
			if (cmd.trim().isEmpty()) {
				cmd = query(ex).getOrDefault("c", "");
			}
			reply(ex, 200, "text/plain", control.command(cmd.trim()));
		}));
		server.createContext("/input", ex -> handle(ex, () -> {
			Map<String, String> q = query(ex);
			float[] move = pair(q.get("move"));
			float[] shoot = pair(q.get("shoot"));
			long ms = Long.parseLong(q.getOrDefault("ms", "500"));
			control.input(move[0], move[1], shoot[0], shoot[1], ms);
			reply(ex, 200, "text/plain", "ok");
		}));
		server.createContext("/screenshot", ex -> handle(ex, () -> {
			byte[] png = control.screenshot(5000);
			reply(ex, 200, "image/png", png);
		}));
		server.createContext("/click", ex -> handle(ex, () -> {
			Map<String, String> q = query(ex);
			control.click(Integer.parseInt(q.get("x")), Integer.parseInt(q.get("y")));
			reply(ex, 200, "text/plain", "ok");
		}));
		server.createContext("/key", ex -> handle(ex, () -> {
			control.key(query(ex).get("name"));
			reply(ex, 200, "text/plain", "ok");
		}));
		server.createContext("/quit", ex -> handle(ex, () -> {
			reply(ex, 200, "text/plain", "bye");
			com.badlogic.gdx.Gdx.app.exit();
		}));
		server.createContext("/help", ex -> handle(ex, () -> reply(ex, 200, "text/plain", HELP)));
		server.createContext("/", ex -> handle(ex, () -> reply(ex, 404, "text/plain", HELP)));
		server.start();
		System.out.println("Control API listening on http://127.0.0.1:" + port + "/help");
	}

	static final String HELP = "SpaceMania control API\n"
			+ "GET  /state                               game state JSON\n"
			+ "POST /command  body=console command(s)    e.g. start;set gridrender 2\n"
			+ "POST /input?move=x,y&shoot=x,y&ms=500     drive the ship, values -1..1\n"
			+ "GET  /screenshot                          PNG of the current frame\n";

	interface Action {
		void run() throws Exception;
	}

	private void handle(HttpExchange ex, Action action) {
		try {
			action.run();
		} catch (Throwable t) {
			try {
				reply(ex, 500, "text/plain", "Error: " + t);
			} catch (IOException ignored) {
			}
		} finally {
			ex.close();
		}
	}

	private static float[] pair(String value) {
		if (value == null || value.isEmpty()) {
			return new float[] { 0, 0 };
		}
		String[] parts = value.split(",");
		return new float[] { Float.parseFloat(parts[0]), Float.parseFloat(parts[1]) };
	}

	private static Map<String, String> query(HttpExchange ex) throws IOException {
		Map<String, String> result = new HashMap<String, String>();
		String q = ex.getRequestURI().getRawQuery();
		if (q == null) {
			return result;
		}
		for (String part : q.split("&")) {
			int eq = part.indexOf('=');
			if (eq > 0) {
				result.put(URLDecoder.decode(part.substring(0, eq), "UTF-8"), URLDecoder.decode(part.substring(eq + 1), "UTF-8"));
			}
		}
		return result;
	}

	private static String readBody(HttpExchange ex) throws IOException {
		InputStream in = ex.getRequestBody();
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		byte[] buf = new byte[4096];
		int n;
		while ((n = in.read(buf)) > 0) {
			out.write(buf, 0, n);
		}
		return new String(out.toByteArray(), StandardCharsets.UTF_8);
	}

	private static void reply(HttpExchange ex, int code, String type, String body) throws IOException {
		reply(ex, code, type + "; charset=utf-8", body.getBytes(StandardCharsets.UTF_8));
	}

	private static void reply(HttpExchange ex, int code, String type, byte[] body) throws IOException {
		ex.getResponseHeaders().set("Content-Type", type);
		ex.sendResponseHeaders(code, body.length);
		OutputStream os = ex.getResponseBody();
		os.write(body);
		os.close();
	}
}
