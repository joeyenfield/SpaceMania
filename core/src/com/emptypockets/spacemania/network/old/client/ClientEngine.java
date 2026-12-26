package com.emptypockets.spacemania.network.old.client;

import java.util.ArrayList;

import com.emptypockets.spacemania.Constants;
import com.emptypockets.spacemania.holders.ArrayListProcessor;
import com.emptypockets.spacemania.holders.SingleProcessor;
import com.emptypockets.spacemania.network.old.client.player.ClientPlayer;
import com.emptypockets.spacemania.network.old.client.player.ClientPlayerManager;
import com.emptypockets.spacemania.network.old.engine.Engine;
import com.emptypockets.spacemania.network.old.engine.entities.Entity;
import com.emptypockets.spacemania.network.old.engine.entities.players.PlayerEntity;
import com.emptypockets.spacemania.network.old.engine.grid.GridSystem;
import com.emptypockets.spacemania.network.old.engine.particles.ParticleSystem;

public class ClientEngine extends Engine {

	ParticleSystem particleSystem;
	GridSystem gridManager;

	GridEffects gridEffects;
	int gridSizeX = Constants.GRID_SIZE_X;
	int gridSizeY = Constants.GRID_SIZE_Y;

	int maxParticles = Constants.DEFAULT_PARTICLES;
	boolean dynamicGrid = Constants.GRID_DYNAMIC;

	long lastServerUpdateTime = 0;

	ArrayList<PlayerEntity> tempPlayerEntityHolder;

	SingleProcessor<Entity> updateGridProcessor = null;

	ClientPlayerManager playerData;

	public ClientEngine() {
		super();
		playerData = new ClientPlayerManager();
		tempPlayerEntityHolder = new ArrayList<PlayerEntity>();
		particleSystem = new ParticleSystem(this);
		particleSystem.setMaxParticles(maxParticles);

		gridManager = new GridSystem();
		gridManager.setup(gridSizeX, gridSizeY, getRegion());
		gridManager.setRenderType(Constants.GRID_RENDER);

		getEntityManager().register(particleSystem);
		gridEffects = new GridEffects(this);
		getEntityManager().register(gridEffects);
		// Keeps the grid laid out over the room whenever the room is resized
		addRegionListener(gridManager);
		addRegionListener(particleSystem.getPartition());

		setDynamicGrid(Constants.GRID_DYNAMIC);
	}

	public GridSystem getGridData() {
		return gridManager;
	}

	public GridEffects getGridEffects() {
		return gridEffects;
	}

	/** Changes the grid resolution; also becomes the default for new games. */
	public void setGridSize(int sizeX, int sizeY) {
		gridManager.setSize(sizeX, sizeY);
		gridSizeX = gridManager.getSizeX();
		gridSizeY = gridManager.getSizeY();
		Constants.GRID_SIZE_X = gridSizeX;
		Constants.GRID_SIZE_Y = gridSizeY;
	}

	/** GridSystem.RENDER_*; also becomes the default for new games. */
	public void setGridRender(int renderType) {
		gridManager.setRenderType(renderType);
		Constants.GRID_RENDER = gridManager.getRenderType();
	}

	public void setMaxParticles(int max) {
		maxParticles = Math.max(0, max);
		particleSystem.setMaxParticles(maxParticles);
		Constants.DEFAULT_PARTICLES = maxParticles;
	}

	@Override
	public void updateEntities(float deltaTime) {
		super.updateEntities(deltaTime);

		// Get Players and draw pixels
		tempPlayerEntityHolder.clear();
		getEntityManager().filterEntities(PlayerEntity.class, tempPlayerEntityHolder);

		int count = tempPlayerEntityHolder.size();
		for (int i = 0; i < count; i++) {
			particleSystem.drawPlayerTrail(this, tempPlayerEntityHolder.get(i));
		}
		tempPlayerEntityHolder.clear();

		particleSystem.update();

		updateGrid(deltaTime);
	}

	public void updateGrid(float deltaTime) {
		if (!dynamicGrid) {
			return;
		}

		if (updateGridProcessor == null) {
			updateGridProcessor = new SingleProcessor<Entity>() {

				@Override
				public void process(Entity entity) {
					gridEffects.applyContinuous(entity);
				}
			};
		}
		getEntityManager().process(updateGridProcessor);
		gridManager.update(deltaTime);
	}

	@Override
	public void update() {
		super.update();
		logEntity("client");
	}

	public ParticleSystem getParticleSystem() {
		return particleSystem;
	}

	public boolean isDynamicGrid() {
		return dynamicGrid;
	}

	/**
	 * Dynamic grids react to bullets; static grids stay flat (and cost nothing
	 * to simulate). Also becomes the default for new games.
	 */
	public void setDynamicGrid(boolean dynamicGrid) {
		this.dynamicGrid = dynamicGrid;
		Constants.GRID_DYNAMIC = dynamicGrid;
		if (!dynamicGrid) {
			gridManager.resetToRest();
		}
	}

	public long getLastServerUpdateTime() {
		return lastServerUpdateTime;
	}

	public void setLastServerUpdateTime(long lastServerUpdateTime) {
		this.lastServerUpdateTime = lastServerUpdateTime;
	}

	public ClientPlayerManager getPlayerData() {
		return playerData;
	}

}