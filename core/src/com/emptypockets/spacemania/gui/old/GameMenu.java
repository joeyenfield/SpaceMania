package com.emptypockets.spacemania.gui.old;

import com.badlogic.gdx.Input.Keys;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.CheckBox;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.SelectBox;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Slider;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.ui.TextField;
import com.badlogic.gdx.scenes.scene2d.ui.Window;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.emptypockets.spacemania.Constants;
import com.emptypockets.spacemania.gui.old.renderer.engine.GridLook;
import com.emptypockets.spacemania.network.old.client.ClientEngine;
import com.emptypockets.spacemania.network.old.client.ClientManager;
import com.emptypockets.spacemania.network.old.engine.grid.GridSystem;

/**
 * In game menu: start / stop / join games and change the settings that were
 * previously only reachable through console commands.
 * <p>
 * Every control goes through the same engine calls as the console commands, and
 * the menu re-reads the live values while it is open, so the two always agree.
 * Settings changed with no game running become the defaults for the next game.
 */
public class GameMenu extends Window {
	public static final String START_COMMAND = "start";
	public static final String STOP_COMMAND = "disconnect;host stop";

	private static final String[] RENDER_NAMES = { "None", "Texture", "Neon" };

	private final ClientManager client;
	private final Runnable toggleConsole;

	private final Label status;
	private final TextButton startButton;
	private final TextButton stopButton;
	private final TextField serverField;
	private final TextButton joinButton;

	private final SelectBox<String> gridRender;
	private final CheckBox gridDynamic;
	private final Slider gridDensity;
	private final Label gridDensityValue;
	private final Slider roomSize;
	private final Label roomSizeValue;
	private final Slider particles;
	private final Label particlesValue;
	private final CheckBox textures;
	private final CheckBox debug;
	private final CheckBox glow;

	/** Set while the menu is copying live values into its widgets. */
	private boolean syncing = false;
	private float syncTimer = 0;
	private boolean wasRunning = false;
	private int appliedRoomSize = -1;

	public GameMenu(ClientManager client, Skin skin, float rowHeight, Runnable toggleConsole) {
		super("SpaceMania  -  Esc to show / hide", skin);
		this.client = client;
		this.toggleConsole = toggleConsole;
		setMovable(true);
		setModal(false);
		setKeepWithinStage(true);
		pad(34, 16, 12, 16);
		defaults().space(4);
		float buttonHeight = Math.min(rowHeight, 44);
		float fieldHeight = buttonHeight * 0.8f;

		status = new Label("", skin);
		startButton = new TextButton("Start local game", skin);
		stopButton = new TextButton("Stop game", skin);
		serverField = new TextField("localhost", skin);
		joinButton = new TextButton("Join", skin);

		gridRender = new SelectBox<String>(skin);
		gridRender.setItems(RENDER_NAMES);
		gridDynamic = new CheckBox(" Reacts to shots", skin);
		gridDensity = new Slider(16, GridSystem.MAX_SIZE, 16, false, skin);
		gridDensityValue = new Label("", skin);

		roomSize = new Slider(500, 5000, 250, false, skin);
		roomSizeValue = new Label("", skin);
		particles = new Slider(0, 5000, 250, false, skin);
		particlesValue = new Label("", skin);

		textures = new CheckBox(" Draw textures", skin);
		debug = new CheckBox(" Debug overlay", skin);
		glow = new CheckBox(" Glow", skin);

		TextButton consoleButton = new TextButton("Console", skin);
		TextButton closeButton = new TextButton("Close", skin);

		// Layout
		add(status).colspan(3).left().padBottom(2);
		row();
		Table game = new Table();
		game.defaults().space(6).height(buttonHeight);
		game.add(startButton).expandX().fillX();
		game.add(stopButton).expandX().fillX();
		add(game).colspan(3).fillX();
		row();
		add(new Label("Server", skin)).left();
		add(serverField).height(fieldHeight).expandX().fillX();
		add(joinButton).height(fieldHeight).width(90);
		row();

		section("Grid", skin);
		add(new Label("Style", skin)).left();
		add(gridRender).colspan(2).left().width(160).height(fieldHeight);
		row();
		add();
		add(gridDynamic).colspan(2).left();
		row();
		add(new Label("Density", skin)).left();
		add(gridDensity).expandX().fillX();
		add(gridDensityValue).width(90).left();
		row();

		section("World", skin);
		add(new Label("Room size", skin)).left();
		add(roomSize).expandX().fillX();
		add(roomSizeValue).width(90).left();
		row();
		add(new Label("Particles", skin)).left();
		add(particles).expandX().fillX();
		add(particlesValue).width(90).left();
		row();

		section("Display", skin);
		add();
		Table checks = new Table();
		checks.add(glow).left().padRight(24);
		checks.add(textures).left().padRight(24);
		checks.add(debug).left();
		add(checks).colspan(2).left();
		row();

		Table bottom = new Table();
		bottom.defaults().space(6).height(buttonHeight);
		bottom.add(consoleButton).expandX().fillX();
		bottom.add(closeButton).expandX().fillX();
		add(bottom).colspan(3).fillX().padTop(6);

		// Behaviour
		startButton.addListener(new ChangeListener() {
			@Override
			public void changed(ChangeEvent event, Actor actor) {
				run(START_COMMAND);
			}
		});
		stopButton.addListener(new ChangeListener() {
			@Override
			public void changed(ChangeEvent event, Actor actor) {
				run(STOP_COMMAND);
			}
		});
		joinButton.addListener(new ChangeListener() {
			@Override
			public void changed(ChangeEvent event, Actor actor) {
				String address = serverField.getText().trim();
				run("connect " + address + ";login user" + MathUtils.random(1000) + ";lobby");
			}
		});
		gridRender.addListener(new ChangeListener() {
			@Override
			public void changed(ChangeEvent event, Actor actor) {
				if (syncing) {
					return;
				}
				int type = gridRender.getSelectedIndex();
				Constants.GRID_RENDER = type;
				if (engine() != null) {
					engine().setGridRender(type);
				}
			}
		});
		gridDynamic.addListener(new ChangeListener() {
			@Override
			public void changed(ChangeEvent event, Actor actor) {
				if (syncing) {
					return;
				}
				Constants.GRID_DYNAMIC = gridDynamic.isChecked();
				if (engine() != null) {
					engine().setDynamicGrid(gridDynamic.isChecked());
				}
			}
		});
		gridDensity.addListener(new ChangeListener() {
			@Override
			public void changed(ChangeEvent event, Actor actor) {
				int n = (int) gridDensity.getValue();
				gridDensityValue.setText(n + " x " + n);
				if (syncing || gridDensity.isDragging()) {
					return;
				}
				applyGridDensity(n);
			}
		});
		// Rebuild the grid once, when the slider is let go
		gridDensity.addListener(new InputListener() {
			@Override
			public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
				return true;
			}

			@Override
			public void touchUp(InputEvent event, float x, float y, int pointer, int button) {
				applyGridDensity((int) gridDensity.getValue());
			}
		});
		roomSize.addListener(new ChangeListener() {
			@Override
			public void changed(ChangeEvent event, Actor actor) {
				int size = (int) roomSize.getValue();
				roomSizeValue.setText(String.valueOf(size * 2));
				if (syncing || roomSize.isDragging()) {
					return;
				}
				applyRoomSize(size);
			}
		});
		roomSize.addListener(new InputListener() {
			@Override
			public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
				return true;
			}

			@Override
			public void touchUp(InputEvent event, float x, float y, int pointer, int button) {
				applyRoomSize((int) roomSize.getValue());
			}
		});
		particles.addListener(new ChangeListener() {
			@Override
			public void changed(ChangeEvent event, Actor actor) {
				int count = (int) particles.getValue();
				particlesValue.setText(String.valueOf(count));
				if (syncing) {
					return;
				}
				Constants.DEFAULT_PARTICLES = count;
				if (engine() != null) {
					engine().setMaxParticles(count);
				}
			}
		});
		textures.addListener(new ChangeListener() {
			@Override
			public void changed(ChangeEvent event, Actor actor) {
				if (!syncing) {
					Constants.RENDER_TEXTURE = textures.isChecked();
				}
			}
		});
		debug.addListener(new ChangeListener() {
			@Override
			public void changed(ChangeEvent event, Actor actor) {
				if (!syncing) {
					Constants.RENDER_DEBUG = debug.isChecked();
				}
			}
		});
		glow.addListener(new ChangeListener() {
			@Override
			public void changed(ChangeEvent event, Actor actor) {
				if (!syncing) {
					GridLook.bloom = glow.isChecked();
				}
			}
		});
		consoleButton.addListener(new ChangeListener() {
			@Override
			public void changed(ChangeEvent event, Actor actor) {
				GameMenu.this.toggleConsole.run();
			}
		});
		closeButton.addListener(new ChangeListener() {
			@Override
			public void changed(ChangeEvent event, Actor actor) {
				setVisible(false);
			}
		});

		syncFromGame();
		pack();
	}

	/** The skin has no disabled look, so dim and block disabled buttons. */
	private static void setEnabled(TextButton button, boolean enabled) {
		button.setDisabled(!enabled);
		button.setTouchable(enabled ? Touchable.enabled : Touchable.disabled);
		button.getColor().a = enabled ? 1f : 0.35f;
	}

	private void section(String title, Skin skin) {
		Label label = new Label(title, skin);
		label.setColor(0.4f, 0.85f, 1f, 1f);
		add(label).colspan(3).left().padTop(6);
		row();
	}

	private ClientEngine engine() {
		return client.getEngine();
	}

	public boolean isGameRunning() {
		return client.getEngine() != null && client.isLoggedIn();
	}

	private void run(String command) {
		client.getCommand().processCommand(command);
		syncFromGame();
	}

	private void applyGridDensity(int n) {
		n = MathUtils.clamp(n, GridSystem.MIN_SIZE, GridSystem.MAX_SIZE);
		Constants.GRID_SIZE_X = n;
		Constants.GRID_SIZE_Y = n;
		if (engine() != null && (engine().getGridData().getSizeX() != n || engine().getGridData().getSizeY() != n)) {
			engine().setGridSize(n, n);
		}
	}

	private void applyRoomSize(int size) {
		Constants.DEFAULT_ROOM_SIZE = size;
		if (isGameRunning() && size != appliedRoomSize) {
			client.resizeRoom(size);
			appliedRoomSize = size;
		}
	}

	/** Copies live game state into the widgets. */
	public void syncFromGame() {
		syncing = true;
		try {
			boolean running = isGameRunning();
			boolean connecting = client.getEngine() != null && !client.isLoggedIn();
			if (running) {
				status.setText("Game running" + (client.getPlayer() != null ? " - playing as " + client.getPlayer().getUsername() : ""));
			} else if (connecting) {
				status.setText("Connecting...");
			} else {
				status.setText("No game running");
			}
			setEnabled(startButton, !running && !connecting);
			setEnabled(stopButton, running || connecting);
			setEnabled(joinButton, !running && !connecting);

			ClientEngine engine = engine();
			GridSystem grid = engine == null ? null : engine.getGridData();
			gridRender.setSelectedIndex(grid == null ? Constants.GRID_RENDER : grid.getRenderType());
			gridDynamic.setChecked(engine == null ? Constants.GRID_DYNAMIC : engine.isDynamicGrid());
			if (!gridDensity.isDragging()) {
				gridDensity.setValue(grid == null ? Constants.GRID_SIZE_X : grid.getSizeX());
			}
			gridDensityValue.setText((int) gridDensity.getValue() + " x " + (int) gridDensity.getValue());

			if (!roomSize.isDragging()) {
				float half = engine == null ? Constants.DEFAULT_ROOM_SIZE : engine.getRegion().width / 2;
				roomSize.setValue(half);
			}
			roomSizeValue.setText(String.valueOf((int) roomSize.getValue() * 2));

			if (!particles.isDragging()) {
				particles.setValue(Constants.DEFAULT_PARTICLES);
			}
			particlesValue.setText(String.valueOf((int) particles.getValue()));
			textures.setChecked(Constants.RENDER_TEXTURE);
			debug.setChecked(Constants.RENDER_DEBUG);
			glow.setChecked(GridLook.bloom);
		} finally {
			syncing = false;
		}
	}

	@Override
	public void act(float delta) {
		super.act(delta);
		boolean running = isGameRunning();
		if (running && !wasRunning) {
			// A game just started: apply a room size chosen beforehand, then get out of the way
			appliedRoomSize = -1;
			if (engine() != null && (int) (engine().getRegion().width / 2) != (int) Constants.DEFAULT_ROOM_SIZE) {
				applyRoomSize((int) Constants.DEFAULT_ROOM_SIZE);
			}
			setVisible(false);
		} else if (!running && wasRunning) {
			// Game ended: bring the menu back
			setVisible(true);
		}
		wasRunning = running;

		syncTimer -= delta;
		if (isVisible() && syncTimer <= 0) {
			syncTimer = 0.25f;
			syncFromGame();
		}
	}

	public void toggle() {
		setVisible(!isVisible());
		if (isVisible()) {
			syncFromGame();
			toFront();
		}
	}

	public void centerOnStage() {
		if (getStage() != null) {
			setPosition((getStage().getWidth() - getWidth()) / 2, (getStage().getHeight() - getHeight()) / 2);
		}
	}

	/** Esc toggles the menu (unless typing in a text field). */
	public InputListener escapeListener() {
		return new InputListener() {
			@Override
			public boolean keyDown(InputEvent event, int keycode) {
				if (keycode == Keys.ESCAPE) {
					toggle();
					return true;
				}
				return false;
			}
		};
	}
}
