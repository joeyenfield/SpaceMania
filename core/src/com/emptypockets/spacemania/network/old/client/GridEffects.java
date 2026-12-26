package com.emptypockets.spacemania.network.old.client;

import com.emptypockets.spacemania.network.old.engine.EntityManagerInterface;
import com.emptypockets.spacemania.network.old.engine.entities.Entity;
import com.emptypockets.spacemania.network.old.engine.entities.MovingEntity;
import com.emptypockets.spacemania.network.old.engine.entities.bullets.BulletEntity;
import com.emptypockets.spacemania.network.old.engine.entities.collectable.CollectableEntity;
import com.emptypockets.spacemania.network.old.engine.entities.enemy.EnemyEntity;
import com.emptypockets.spacemania.network.old.engine.entities.players.PlayerEntity;
import com.emptypockets.spacemania.network.old.engine.grid.GridSystem;

/**
 * Decides what pushes the space grid around: bullets drag it along as they fly
 * (the renderer also bends the lines around each bullet), kills send out a
 * shockwave and punch the sheet into the screen, and the player's ship gently
 * wakes the grid.
 * <p>
 * All public fields can be changed at runtime with the "gridfx" console command.
 */
public class GridEffects implements EntityManagerInterface {
	// Bullets: a moving mass pulling the sheet in and down behind it
	public static float bulletPull = 3f;
	public static float bulletPullRadius = 110f;
	public static float bulletSink = -20f;
	public static float bulletSinkRadius = 70f;
	// Bullet hitting something / expiring
	public static float bulletPop = 8f;
	public static float bulletPopRadius = 90f;

	// Enemy killed: shockwave plus a punch into the screen
	public static float killBlast = 14f;
	public static float killBlastRadius = 200f;
	public static float killSink = -250f;
	public static float killSinkRadius = 90f;

	// Player killed
	public static float playerDeathBlast = 30f;
	public static float playerDeathBlastRadius = 300f;
	public static float playerDeathSink = -300f;

	// Player spawning pulls space in
	public static float spawnPull = 50f;
	public static float spawnPullRadius = 250f;

	// Player ship moving
	public static float shipWake = 0.6f;
	public static float shipWakeRadius = 70f;

	private final ClientEngine engine;

	public GridEffects(ClientEngine engine) {
		this.engine = engine;
	}

	private GridSystem grid() {
		return engine.getGridData();
	}

	/** Called every frame before the grid steps. */
	public void applyContinuous(Entity entity) {
		GridSystem grid = grid();
		float x = entity.getPos().x;
		float y = entity.getPos().y;
		if (entity instanceof BulletEntity) {
			if (bulletPull != 0) {
				grid.applyImplosiveForce(bulletPull, x, y, bulletPullRadius);
			}
			if (bulletSink != 0) {
				grid.applyDirectedForce(0, 0, bulletSink * 0.1f, x, y, bulletSinkRadius);
			}
		} else if (entity instanceof PlayerEntity && shipWake != 0 && entity instanceof MovingEntity) {
			float speed = ((MovingEntity) entity).getVel().len() / 60f;
			if (speed > 0.5f) {
				grid.applyExplosiveForce(shipWake * speed, x, y, shipWakeRadius);
			}
		}
	}

	/** Sets off a grid effect at a point without anything dying (for tuning). */
	public void test(String kind, float x, float y) {
		GridSystem grid = grid();
		if ("death".equals(kind)) {
			grid.applyExplosiveForce(playerDeathBlast, x, y, playerDeathBlastRadius);
			grid.applyDirectedForce(0, 0, playerDeathSink, x, y, playerDeathBlastRadius * 0.5f);
		} else if ("spawn".equals(kind)) {
			grid.applyImplosiveForce(spawnPull, x, y, spawnPullRadius);
		} else {
			grid.applyExplosiveForce(killBlast, x, y, killBlastRadius);
			grid.applyDirectedForce(0, 0, killSink, x, y, killSinkRadius);
		}
	}

	@Override
	public void entityAdded(Entity entity) {
		if (entity instanceof PlayerEntity && spawnPull != 0 && engine.isDynamicGrid()) {
			grid().applyImplosiveForce(spawnPull, entity.getPos().x, entity.getPos().y, spawnPullRadius);
		}
	}

	@Override
	public void entityRemoved(Entity entity, boolean killed) {
		if (!engine.isDynamicGrid()) {
			return;
		}
		float x = entity.getPos().x;
		float y = entity.getPos().y;
		GridSystem grid = grid();
		if (entity instanceof BulletEntity) {
			if (bulletPop != 0) {
				grid.applyExplosiveForce(bulletPop, x, y, bulletPopRadius);
			}
			return;
		}
		if (!killed || entity instanceof CollectableEntity) {
			return;
		}
		if (entity instanceof PlayerEntity) {
			grid.applyExplosiveForce(playerDeathBlast, x, y, playerDeathBlastRadius);
			grid.applyDirectedForce(0, 0, playerDeathSink, x, y, playerDeathBlastRadius * 0.5f);
		} else if (entity instanceof EnemyEntity || entity.isExplodes()) {
			grid.applyExplosiveForce(killBlast, x, y, killBlastRadius);
			grid.applyDirectedForce(0, 0, killSink, x, y, killSinkRadius);
		}
	}
}
