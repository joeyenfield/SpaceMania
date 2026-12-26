package com.emptypockets.spacemania.network.old.engine.grid;

import java.util.Arrays;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Rectangle;
import com.emptypockets.spacemania.network.old.engine.EngineRegionListener;

/**
 * Spring mass "space" grid in the style of Geometry Wars.
 * <p>
 * Every node is joined to its neighbours by springs that are slightly
 * stretched at rest, so the sheet is under tension and disturbances travel
 * across it as ripples. Nodes also move in z (into / out of the screen), which
 * the renderer shows with perspective so pushes look like dents and bulges.
 * Only the border and a sparse set of interior nodes are anchored, weakly, so
 * the grid always settles back to flat.
 * <p>
 * Nodes are flat arrays (index = y * sizeX + x) so the solver is cache friendly
 * and allocation free. The grid sleeps once settled, so a calm grid costs
 * nothing, and it steps at a fixed 60 Hz so it behaves the same at any frame
 * rate. Force constants are per step at that rate.
 */
public class GridSystem implements EngineRegionListener {
	public static final int RENDER_NONE = 0;
	public static final int RENDER_TEXTURE = 1;
	public static final int RENDER_PATH = 2;

	/** Mesh indices are 16 bit, so at most 256 x 256 nodes. */
	public static final int MIN_SIZE = 4;
	public static final int MAX_SIZE = 256;

	public static final float STEP_SECONDS = 1 / 60f;
	private static final int MAX_STEPS_PER_UPDATE = 4;

	// Sleep once everything is this close to rest
	private static final float SLEEP_VEL2 = 1e-4f;
	private static final float SLEEP_DISP2 = 1e-2f;

	// Springs between neighbours: pull only when stretched past restLength * tension
	public static float linkStiffness = 0.28f;
	public static float linkDamping = 0.06f;
	public static float linkTension = 0.95f;
	// Weak anchors on every Nth interior node pull the sheet back to flat
	public static int anchorEvery = 3;
	public static float anchorStiffness = 0.002f;
	public static float anchorDamping = 0.02f;

	public static float defaultDamping = 0.98f;
	/** Damping multiplier applied to nodes hit by a force this step. */
	public static float forceDamping = 0.6f;
	/** Safety limit on how far (3D) a node may stray from rest, in cells. */
	public static float maxDisplacementCells = 6f;

	int sizeX = 0;
	int sizeY = 0;
	final Rectangle bounds = new Rectangle();
	float cellWidth;
	float cellHeight;

	float[] posX, posY, posZ;
	float[] velX, velY, velZ;
	float[] accX, accY, accZ;
	float[] restX, restY;
	float[] damping;
	boolean[] anchored;

	int renderType = RENDER_PATH;

	boolean awake = false;
	float accumulator = 0;

	int structureVersion = 0;
	int positionVersion = 0;

	float lastPhysicsMs = 0;
	int lastStepCount = 0;

	public void setup(int gridSizeX, int gridSizeY, Rectangle region) {
		sizeX = MathUtils.clamp(gridSizeX, MIN_SIZE, MAX_SIZE);
		sizeY = MathUtils.clamp(gridSizeY, MIN_SIZE, MAX_SIZE);
		int n = sizeX * sizeY;
		posX = new float[n];
		posY = new float[n];
		posZ = new float[n];
		velX = new float[n];
		velY = new float[n];
		velZ = new float[n];
		accX = new float[n];
		accY = new float[n];
		accZ = new float[n];
		restX = new float[n];
		restY = new float[n];
		damping = new float[n];
		anchored = new boolean[n];
		for (int y = 1; y < sizeY - 1; y++) {
			for (int x = 1; x < sizeX - 1; x++) {
				anchored[y * sizeX + x] = (x % anchorEvery == 0) && (y % anchorEvery == 0);
			}
		}
		layout(region);
	}

	public void setSize(int gridSizeX, int gridSizeY) {
		setup(gridSizeX, gridSizeY, new Rectangle(bounds));
	}

	@Override
	public void notifyRegionChanged(Rectangle region) {
		if (posX == null || region.equals(bounds)) {
			return;
		}
		layout(region);
	}

	/** Places every node at rest on an even grid over the region. */
	private void layout(Rectangle region) {
		bounds.set(region);
		cellWidth = bounds.width / (sizeX - 1f);
		cellHeight = bounds.height / (sizeY - 1f);
		for (int y = 0; y < sizeY; y++) {
			for (int x = 0; x < sizeX; x++) {
				int i = y * sizeX + x;
				restX[i] = bounds.x + cellWidth * x;
				restY[i] = bounds.y + cellHeight * y;
			}
		}
		resetToRest();
		accumulator = 0;
		structureVersion++;
	}

	/** Snaps every node back to rest and stops all motion. */
	public void resetToRest() {
		if (posX == null) {
			return;
		}
		System.arraycopy(restX, 0, posX, 0, posX.length);
		System.arraycopy(restY, 0, posY, 0, posY.length);
		Arrays.fill(posZ, 0);
		Arrays.fill(velX, 0);
		Arrays.fill(velY, 0);
		Arrays.fill(velZ, 0);
		Arrays.fill(accX, 0);
		Arrays.fill(accY, 0);
		Arrays.fill(accZ, 0);
		Arrays.fill(damping, defaultDamping);
		awake = false;
		positionVersion++;
	}

	// ------------------------------------------------------------------
	// Forces. Positions are world x / y on the grid plane (z = 0).
	// ------------------------------------------------------------------

	/** Interior node index range covered by a circle, or false if none. */
	private final int[] range = new int[4];

	private boolean range(float x, float y, float radius) {
		if (posX == null) {
			return false;
		}
		range[0] = Math.max(1, (int) Math.floor((x - radius - bounds.x) / cellWidth));
		range[1] = Math.min(sizeX - 2, (int) Math.ceil((x + radius - bounds.x) / cellWidth));
		range[2] = Math.max(1, (int) Math.floor((y - radius - bounds.y) / cellHeight));
		range[3] = Math.min(sizeY - 2, (int) Math.ceil((y + radius - bounds.y) / cellHeight));
		return range[0] <= range[1] && range[2] <= range[3];
	}

	/** Pushes nodes away from a point, strongest close in. */
	public void applyExplosiveForce(float force, float x, float y, float radius) {
		if (!range(x, y, radius)) {
			return;
		}
		float r2 = radius * radius;
		for (int gy = range[2]; gy <= range[3]; gy++) {
			int i = gy * sizeX + range[0];
			for (int gx = range[0]; gx <= range[1]; gx++, i++) {
				float dx = posX[i] - x, dy = posY[i] - y, dz = posZ[i];
				float d2 = dx * dx + dy * dy + dz * dz;
				if (d2 < r2) {
					float s = 100f * force / (10000f + d2);
					accX[i] += dx * s;
					accY[i] += dy * s;
					accZ[i] += dz * s;
					damping[i] *= forceDamping;
				}
			}
		}
		awake = true;
	}

	/** Pulls nodes towards a point, like a mass bending space. */
	public void applyImplosiveForce(float force, float x, float y, float radius) {
		if (!range(x, y, radius)) {
			return;
		}
		float r2 = radius * radius;
		for (int gy = range[2]; gy <= range[3]; gy++) {
			int i = gy * sizeX + range[0];
			for (int gx = range[0]; gx <= range[1]; gx++, i++) {
				float dx = x - posX[i], dy = y - posY[i], dz = -posZ[i];
				float d2 = dx * dx + dy * dy + dz * dz;
				if (d2 < r2) {
					float s = 10f * force / (100f + d2);
					accX[i] += dx * s;
					accY[i] += dy * s;
					accZ[i] += dz * s;
					damping[i] *= forceDamping;
				}
			}
		}
		awake = true;
	}

	/** Pushes nodes in a direction (z &lt; 0 pushes into the screen). */
	public void applyDirectedForce(float fx, float fy, float fz, float x, float y, float radius) {
		if (!range(x, y, radius)) {
			return;
		}
		float r2 = radius * radius;
		for (int gy = range[2]; gy <= range[3]; gy++) {
			int i = gy * sizeX + range[0];
			for (int gx = range[0]; gx <= range[1]; gx++, i++) {
				float dx = posX[i] - x, dy = posY[i] - y, dz = posZ[i];
				float d2 = dx * dx + dy * dy + dz * dz;
				if (d2 < r2) {
					float s = 10f / (10f + (float) Math.sqrt(d2));
					accX[i] += fx * s;
					accY[i] += fy * s;
					accZ[i] += fz * s;
				}
			}
		}
		awake = true;
	}

	// ------------------------------------------------------------------
	// Simulation
	// ------------------------------------------------------------------

	/** Advances the simulation by deltaSeconds of game time. */
	public void update(float deltaSeconds) {
		if (!awake || posX == null) {
			accumulator = 0;
			lastStepCount = 0;
			lastPhysicsMs = 0;
			return;
		}
		long start = System.nanoTime();
		accumulator += Math.min(deltaSeconds, 0.25f);
		int steps = 0;
		while (accumulator >= STEP_SECONDS && steps < MAX_STEPS_PER_UPDATE && awake) {
			step();
			accumulator -= STEP_SECONDS;
			steps++;
		}
		if (steps == MAX_STEPS_PER_UPDATE) {
			// Running behind, drop the backlog rather than spiralling
			accumulator = 0;
		}
		if (steps > 0) {
			positionVersion++;
		}
		lastStepCount = steps;
		lastPhysicsMs = (System.nanoTime() - start) / 1e6f;
	}

	/** One fixed step of the spring solver. */
	public void step() {
		final int sx = sizeX;
		final int sy = sizeY;
		final float[] px = posX, py = posY, pz = posZ;
		final float[] vx = velX, vy = velY, vz = velZ;
		final float[] ax = accX, ay = accY, az = accZ;

		// Neighbour springs
		final float targetX = cellWidth * linkTension;
		final float targetY = cellHeight * linkTension;
		for (int y = 0; y < sy; y++) {
			int i = y * sx;
			for (int x = 0; x < sx - 1; x++, i++) {
				link(i, i + 1, targetX);
			}
		}
		for (int y = 0; y < sy - 1; y++) {
			int i = y * sx;
			for (int x = 0; x < sx; x++, i++) {
				link(i, i + sx, targetY);
			}
		}

		// Integrate interior nodes (the border is pinned)
		final float ak = anchorStiffness, ad = anchorDamping;
		final float maxD = maxDisplacementCells * Math.min(cellWidth, cellHeight);
		final float maxD2 = maxD * maxD;
		float maxVel2 = 0;
		float maxDisp2 = 0;
		for (int y = 1; y < sy - 1; y++) {
			int i = y * sx + 1;
			for (int x = 1; x < sx - 1; x++, i++) {
				float ox = px[i] - restX[i];
				float oy = py[i] - restY[i];
				float oz = pz[i];
				if (anchored[i]) {
					ax[i] += -ak * ox - ad * vx[i];
					ay[i] += -ak * oy - ad * vy[i];
					az[i] += -ak * oz - ad * vz[i];
				}

				float nvx = vx[i] + ax[i];
				float nvy = vy[i] + ay[i];
				float nvz = vz[i] + az[i];
				ax[i] = ay[i] = az[i] = 0;

				px[i] += nvx;
				py[i] += nvy;
				pz[i] += nvz;

				float v2 = nvx * nvx + nvy * nvy + nvz * nvz;
				if (v2 < 1e-6f) {
					nvx = nvy = nvz = 0;
					v2 = 0;
				}
				float d = damping[i];
				vx[i] = nvx * d;
				vy[i] = nvy * d;
				vz[i] = nvz * d;
				damping[i] = defaultDamping;

				ox = px[i] - restX[i];
				oy = py[i] - restY[i];
				oz = pz[i];
				float d2 = ox * ox + oy * oy + oz * oz;
				if (d2 > maxD2 || d2 != d2) {
					if (d2 != d2) {
						// NaN guard
						px[i] = restX[i];
						py[i] = restY[i];
						pz[i] = 0;
						vx[i] = vy[i] = vz[i] = 0;
						d2 = 0;
					} else {
						float s = maxD / (float) Math.sqrt(d2);
						px[i] = restX[i] + ox * s;
						py[i] = restY[i] + oy * s;
						pz[i] = oz * s;
						vx[i] *= 0.5f;
						vy[i] *= 0.5f;
						vz[i] *= 0.5f;
						d2 = maxD2;
					}
				}
				if (v2 > maxVel2) {
					maxVel2 = v2;
				}
				if (d2 > maxDisp2) {
					maxDisp2 = d2;
				}
			}
		}

		if (maxVel2 < SLEEP_VEL2 && maxDisp2 < SLEEP_DISP2) {
			resetToRest();
		}
	}

	/** Spring between a and b that only pulls, never pushes (keeps the sheet taut). */
	private void link(int a, int b, float target) {
		float dx = posX[a] - posX[b];
		float dy = posY[a] - posY[b];
		float dz = posZ[a] - posZ[b];
		float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (len <= target) {
			return;
		}
		float s = (len - target) / len * linkStiffness;
		float fx = dx * s - (velX[b] - velX[a]) * linkDamping;
		float fy = dy * s - (velY[b] - velY[a]) * linkDamping;
		float fz = dz * s - (velZ[b] - velZ[a]) * linkDamping;
		accX[a] -= fx;
		accY[a] -= fy;
		accZ[a] -= fz;
		accX[b] += fx;
		accY[b] += fy;
		accZ[b] += fz;
	}

	public int getSizeX() {
		return sizeX;
	}

	public int getSizeY() {
		return sizeY;
	}

	public Rectangle getBounds() {
		return bounds;
	}

	public float getCellWidth() {
		return cellWidth;
	}

	public float getCellHeight() {
		return cellHeight;
	}

	public float[] getPosX() {
		return posX;
	}

	public float[] getPosY() {
		return posY;
	}

	public float[] getPosZ() {
		return posZ;
	}

	public float[] getRestX() {
		return restX;
	}

	public float[] getRestY() {
		return restY;
	}

	/** Changes whenever the grid is resized or moved. */
	public int getStructureVersion() {
		return structureVersion;
	}

	/** Changes whenever any node position changes. */
	public int getPositionVersion() {
		return positionVersion;
	}

	public boolean isAwake() {
		return awake;
	}

	public float getLastPhysicsMs() {
		return lastPhysicsMs;
	}

	public int getLastStepCount() {
		return lastStepCount;
	}

	public void setRenderType(int type) {
		this.renderType = MathUtils.clamp(type, RENDER_NONE, RENDER_PATH);
	}

	public int getRenderType() {
		return renderType;
	}

	public String getRenderTypeName() {
		return renderTypeName(renderType);
	}

	public static String renderTypeName(int type) {
		switch (type) {
		case RENDER_NONE:
			return "none";
		case RENDER_TEXTURE:
			return "texture";
		default:
			return "neon";
		}
	}
}
