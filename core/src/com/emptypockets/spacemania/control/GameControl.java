package com.emptypockets.spacemania.control;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input.Buttons;
import com.badlogic.gdx.Input.Keys;
import com.badlogic.gdx.InputProcessor;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Pixmap.Format;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.utils.BufferUtils;
import com.badlogic.gdx.utils.ScreenUtils;
import com.emptypockets.spacemania.MainGame;
import com.emptypockets.spacemania.console.Console;
import com.emptypockets.spacemania.console.ConsoleListener;
import com.emptypockets.spacemania.gui.old.ClientScreen;
import com.emptypockets.spacemania.network.old.client.ClientEngine;
import com.emptypockets.spacemania.network.old.client.ClientManager;
import com.emptypockets.spacemania.network.old.client.player.MyPlayer;
import com.emptypockets.spacemania.network.old.engine.entities.Entity;
import com.emptypockets.spacemania.network.old.engine.entities.MovingEntity;
import com.emptypockets.spacemania.network.old.engine.grid.GridSystem;
import com.emptypockets.spacemania.network.old.input.OnScreenInput;

/**
 * Programmatic control of a running game: run console commands, drive the
 * local ship, read game state and capture screenshots.
 * <p>
 * Platform code (e.g. the desktop control server) calls these methods from any
 * thread; all game access is marshalled onto the render thread.
 */
public class GameControl {
	private static GameControl instance;

	private final MainGame game;

	// Frame timing (render thread only)
	private long lastFrameNanos = 0;
	private final float[] frameMs = new float[120];
	private int frameIndex = 0;
	private int frameSamples = 0;

	// Pending screenshot requests, fulfilled after a frame has been drawn
	private final ArrayList<ScreenshotRequest> screenshots = new ArrayList<ScreenshotRequest>();

	private static class ScreenshotRequest {
		final CountDownLatch done = new CountDownLatch(1);
		volatile byte[] pixels;
		volatile int width, height;
		volatile Throwable error;
	}

	private GameControl(MainGame game) {
		this.game = game;
	}

	public static synchronized GameControl enable(MainGame game) {
		if (instance == null) {
			instance = new GameControl(game);
		}
		return instance;
	}

	public static GameControl get() {
		return instance;
	}

	public static boolean isEnabled() {
		return instance != null;
	}

	/**
	 * Called by MainGame at the end of every rendered frame.
	 */
	public void afterFrame() {
		long now = System.nanoTime();
		if (lastFrameNanos != 0) {
			frameMs[frameIndex] = (now - lastFrameNanos) / 1e6f;
			frameIndex = (frameIndex + 1) % frameMs.length;
			frameSamples = Math.min(frameSamples + 1, frameMs.length);
		}
		lastFrameNanos = now;

		ScreenshotRequest[] pending;
		synchronized (screenshots) {
			if (screenshots.isEmpty()) {
				return;
			}
			pending = screenshots.toArray(new ScreenshotRequest[screenshots.size()]);
			screenshots.clear();
		}
		// Only grab the pixels here; PNG encoding happens on the caller's thread
		// so screenshots don't stall the game
		byte[] pixels = null;
		Throwable error = null;
		int w = Gdx.graphics.getWidth();
		int h = Gdx.graphics.getHeight();
		try {
			pixels = ScreenUtils.getFrameBufferPixels(0, 0, w, h, true);
		} catch (Throwable t) {
			error = t;
		}
		for (ScreenshotRequest r : pending) {
			r.pixels = pixels;
			r.width = w;
			r.height = h;
			r.error = error;
			r.done.countDown();
		}
	}

	private static byte[] encodePng(byte[] pixels, int w, int h) throws Exception {
		// Force opaque, the back buffer alpha is meaningless here
		for (int i = 3; i < pixels.length; i += 4) {
			pixels[i] = (byte) 255;
		}
		Pixmap pixmap = new Pixmap(w, h, Format.RGBA8888);
		try {
			BufferUtils.copy(pixels, 0, pixmap.getPixels(), pixels.length);
			File tmp = File.createTempFile("spacemania-shot", ".png");
			try {
				PixmapIO.writePNG(Gdx.files.absolute(tmp.getAbsolutePath()), pixmap);
				return Files.readAllBytes(tmp.toPath());
			} finally {
				tmp.delete();
			}
		} finally {
			pixmap.dispose();
		}
	}

	/**
	 * Runs a task on the render thread and waits for its result.
	 */
	public <T> T onGameThread(final Callable<T> task, long timeoutMs) throws Exception {
		final CountDownLatch latch = new CountDownLatch(1);
		final AtomicReference<T> result = new AtomicReference<T>();
		final AtomicReference<Throwable> error = new AtomicReference<Throwable>();
		Gdx.app.postRunnable(new Runnable() {
			@Override
			public void run() {
				try {
					result.set(task.call());
				} catch (Throwable t) {
					error.set(t);
				} finally {
					latch.countDown();
				}
			}
		});
		if (!latch.await(timeoutMs, TimeUnit.MILLISECONDS)) {
			throw new IllegalStateException("Timed out waiting for the game thread");
		}
		if (error.get() != null) {
			throw new RuntimeException(error.get());
		}
		return result.get();
	}

	private ClientScreen screen() {
		return game.screen;
	}

	/**
	 * Runs console command(s) exactly as if typed into the in-game console and
	 * returns what the console printed while running them.
	 */
	public String command(final String commandText) throws Exception {
		return onGameThread(new Callable<String>() {
			@Override
			public String call() {
				ClientScreen screen = screen();
				if (screen == null || screen.getClient() == null) {
					return "Game screen not ready";
				}
				final StringBuilder out = new StringBuilder();
				ConsoleListener capture = new ConsoleListener() {
					@Override
					public void println(Console console, String message) {
						out.append(message).append('\n');
					}

					@Override
					public void printf(Console console, String message, Object... values) {
						out.append(String.format(message, values));
					}

					@Override
					public void print(Console console, String message) {
						out.append(message);
					}
				};
				Console console = screen.getClient().getConsole();
				console.register(capture);
				try {
					screen.getClient().getCommand().processCommand(commandText);
				} finally {
					console.unregister(capture);
				}
				return out.toString();
			}
		}, 10000);
	}

	/**
	 * Drives the local ship for a period. Values are -1..1 per axis, as from the
	 * on screen touch pads. A duration of 0 releases control.
	 */
	public void input(float moveX, float moveY, float shootX, float shootY, long durationMs) {
		ClientScreen screen = screen();
		if (screen != null && screen.getInputProducer() != null) {
			screen.getInputProducer().setOverride(moveX, moveY, shootX, shootY, durationMs);
		}
	}

	/**
	 * Clicks at a window position (pixels, origin top left) through the normal
	 * input pipeline, so it hits menus and buttons exactly like a mouse would.
	 */
	public void click(final int x, final int y) throws Exception {
		onGameThread(new Callable<Void>() {
			@Override
			public Void call() {
				InputProcessor input = Gdx.input.getInputProcessor();
				if (input != null) {
					input.touchDown(x, y, 0, Buttons.LEFT);
					input.touchUp(x, y, 0, Buttons.LEFT);
				}
				return null;
			}
		}, 5000);
	}

	/** Presses and releases a key, e.g. "ESCAPE" (see Input.Keys). */
	public void key(final String name) throws Exception {
		int found = -1;
		String wanted = name.replace('_', ' ');
		for (int c = 0; c < 256 && found < 0; c++) {
			String keyName = Keys.toString(c);
			if (keyName != null && keyName.equalsIgnoreCase(wanted)) {
				found = c;
			}
		}
		final int code = found;
		if (code < 0) {
			throw new IllegalArgumentException("Unknown key " + name);
		}
		onGameThread(new Callable<Void>() {
			@Override
			public Void call() {
				InputProcessor input = Gdx.input.getInputProcessor();
				if (input != null) {
					input.keyDown(code);
					input.keyUp(code);
				}
				return null;
			}
		}, 5000);
	}

	public byte[] screenshot(long timeoutMs) throws Exception {
		ScreenshotRequest request = new ScreenshotRequest();
		synchronized (screenshots) {
			screenshots.add(request);
		}
		if (!request.done.await(timeoutMs, TimeUnit.MILLISECONDS)) {
			synchronized (screenshots) {
				screenshots.remove(request);
			}
			throw new IllegalStateException("Timed out waiting for a frame (is the window minimised?)");
		}
		if (request.error != null) {
			throw new RuntimeException(request.error);
		}
		return encodePng(request.pixels, request.width, request.height);
	}

	public String stateJson() throws Exception {
		return onGameThread(new Callable<String>() {
			@Override
			public String call() {
				return buildState();
			}
		}, 5000);
	}

	private String buildState() {
		Json j = new Json();
		j.begin();
		j.num("fps", Gdx.graphics.getFramesPerSecond());
		float avg = 0, worst = 0;
		for (int i = 0; i < frameSamples; i++) {
			avg += frameMs[i];
			worst = Math.max(worst, frameMs[i]);
		}
		j.num("frameMsAvg", frameSamples == 0 ? 0 : avg / frameSamples);
		j.num("frameMsWorst", worst);
		j.num("width", Gdx.graphics.getWidth());
		j.num("height", Gdx.graphics.getHeight());

		ClientScreen screen = screen();
		ClientManager client = screen == null ? null : screen.getClient();
		ClientEngine engine = client == null ? null : client.getEngine();
		j.bool("gameRunning", engine != null && client.isLoggedIn());
		j.bool("connected", engine != null);
		j.bool("loggedIn", client != null && client.isLoggedIn());
		if (screen != null) {
			j.bool("menuVisible", screen.isMenuVisible());
			j.bool("consoleVisible", screen.isConsoleVisible());
		}

		if (engine != null) {
			j.key("region").begin();
			j.num("x", engine.getRegion().x);
			j.num("y", engine.getRegion().y);
			j.num("width", engine.getRegion().width);
			j.num("height", engine.getRegion().height);
			j.end();
			j.num("entities", engine.getEntityManager().getSize());

			GridSystem grid = engine.getGridData();
			j.key("grid").begin();
			j.str("render", grid.getRenderTypeName());
			j.bool("dynamic", engine.isDynamicGrid());
			j.num("sizeX", grid.getSizeX());
			j.num("sizeY", grid.getSizeY());
			j.bool("awake", grid.isAwake());
			j.num("physicsMs", grid.getLastPhysicsMs());
			j.num("physicsStepsLastFrame", grid.getLastStepCount());
			j.end();
		}

		MyPlayer player = client == null ? null : client.getPlayer();
		if (player != null) {
			j.key("player").begin();
			j.num("scrap", player.getScrapCount());
			j.num("deaths", player.getDeathsCount());
			Entity ship = engine == null ? null : engine.getEntityManager().getEntityById(player.getEntityId());
			j.bool("alive", ship != null);
			if (ship != null) {
				j.num("x", ship.getPos().x);
				j.num("y", ship.getPos().y);
				if (ship instanceof MovingEntity) {
					j.num("vx", ((MovingEntity) ship).getVel().x);
					j.num("vy", ((MovingEntity) ship).getVel().y);
				}
			}
			j.end();
		}
		j.end();
		return j.toString();
	}

	/** Minimal JSON writer, avoids pulling in a dependency. */
	private static class Json {
		final StringBuilder sb = new StringBuilder();
		boolean first = true;

		Json begin() {
			sb.append('{');
			first = true;
			return this;
		}

		Json end() {
			sb.append('}');
			first = false;
			return this;
		}

		Json key(String k) {
			if (!first) {
				sb.append(',');
			}
			first = false;
			sb.append('"').append(k).append("\":");
			return this;
		}

		void num(String k, float v) {
			key(k);
			if (Float.isNaN(v) || Float.isInfinite(v)) {
				sb.append("null");
			} else if (v == (long) v) {
				sb.append((long) v);
			} else {
				sb.append(String.format(Locale.ROOT, "%.3f", v));
			}
		}

		void bool(String k, boolean v) {
			key(k).sb.append(v);
		}

		void str(String k, String v) {
			key(k).sb.append('"').append(v.replace("\\", "\\\\").replace("\"", "\\\"")).append('"');
		}

		@Override
		public String toString() {
			return sb.toString();
		}
	}
}
