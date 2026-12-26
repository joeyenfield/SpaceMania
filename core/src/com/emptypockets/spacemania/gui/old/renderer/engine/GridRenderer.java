package com.emptypockets.spacemania.gui.old.renderer.engine;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;

import com.badlogic.gdx.Application.ApplicationType;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.Texture.TextureFilter;
import com.badlogic.gdx.graphics.Texture.TextureWrap;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.VertexAttributes.Usage;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.utils.Disposable;
import com.emptypockets.spacemania.network.old.engine.grid.GridSystem;

/**
 * Draws the space grid as one GPU mesh with a vertex per grid node.
 * <p>
 * The vertex shader adds perspective for nodes the simulation has pushed in
 * or out of the screen. In neon mode the fragment shader draws the lines and
 * bends space around "wells" (bullets and the player's ship) added each frame
 * with {@link #addWell}. See GridLook for the settings.
 * <p>
 * Vertices are only uploaded when the simulation has moved, so a calm grid
 * costs one draw call.
 */
public class GridRenderer implements Disposable {
	private static final int FLOATS_PER_VERTEX = 5; // position xyz, rest xy

	ShaderProgram neonShader;
	ShaderProgram textureShader;
	Texture gridTexture;

	Mesh mesh;
	float[] vertices;
	int meshSizeX = -1;
	int meshSizeY = -1;
	int uploadedStructureVersion = -1;
	int uploadedPositionVersion = -1;
	GridSystem uploadedGrid = null;

	final int maxWells;
	final float[] wells;
	final float[] wellParams;
	int wellCount = 0;

	boolean shadersOk = true;

	public GridRenderer() {
		ShaderProgram.pedantic = false;
		maxWells = pickMaxWells();
		wells = new float[maxWells * 4];
		wellParams = new float[maxWells * 4];

		String vertex = Gdx.files.internal("shaders/grid.vert").readString();
		String defines = "#define MAX_WELLS " + maxWells + "\n";
		neonShader = compile(vertex, defines + Gdx.files.internal("shaders/grid_neon.frag").readString(), "neon");
		textureShader = compile(vertex, Gdx.files.internal("shaders/grid_texture.frag").readString(), "texture");

		gridTexture = new Texture(Gdx.files.internal("back.png"), true);
		gridTexture.setWrap(TextureWrap.Repeat, TextureWrap.Repeat);
		gridTexture.setFilter(TextureFilter.MipMapLinearLinear, TextureFilter.Linear);
	}

	/** Two vec4 uniforms per well; leave room for the other uniforms. */
	private static int pickMaxWells() {
		int vectors = 0;
		try {
			IntBuffer buffer = ByteBuffer.allocateDirect(16 * 4).order(ByteOrder.nativeOrder()).asIntBuffer();
			Gdx.gl.glGetIntegerv(GL20.GL_MAX_FRAGMENT_UNIFORM_VECTORS, buffer);
			vectors = buffer.get(0);
			// Clear any error from drivers that don't know the enum
			Gdx.gl.glGetError();
		} catch (Throwable ignored) {
		}
		if (vectors <= 0) {
			vectors = Gdx.app.getType() == ApplicationType.Desktop ? 256 : 32;
		}
		return Math.max(4, Math.min(64, (vectors - 24) / 2));
	}

	private ShaderProgram compile(String vertex, String fragment, String name) {
		ShaderProgram program = new ShaderProgram(vertex, fragment);
		if (!program.isCompiled()) {
			Gdx.app.error("GridRenderer", "Grid " + name + " shader failed to compile:\n" + program.getLog());
			shadersOk = false;
		}
		return program;
	}

	public boolean isAvailable() {
		return shadersOk;
	}

	public int getMaxWells() {
		return maxWells;
	}

	/** Starts a new frame's list of space-bending wells. */
	public void clearWells() {
		wellCount = 0;
	}

	/**
	 * Adds a mass that bends space, moving from (tailX, tailY) to (headX,
	 * headY). Returns false once the list is full.
	 */
	public boolean addWell(float headX, float headY, float tailX, float tailY, float radius, float strength, float glow) {
		if (wellCount >= maxWells) {
			return false;
		}
		int o = wellCount * 4;
		wells[o] = headX;
		wells[o + 1] = headY;
		wells[o + 2] = tailX;
		wells[o + 3] = tailY;
		wellParams[o] = radius;
		wellParams[o + 1] = strength;
		wellParams[o + 2] = glow;
		wellParams[o + 3] = 0;
		wellCount++;
		return true;
	}

	/** World units between grid lines: a whole number of cells near the target spacing. */
	public float lineSpacing(float cellSize) {
		float target = GridLook.lineSpacing;
		if (cellSize <= 0) {
			return target;
		}
		if (cellSize < target) {
			return cellSize * Math.max(1, Math.round(target / cellSize));
		}
		return cellSize / Math.max(1, Math.round(cellSize / target));
	}

	private void ensureMesh(GridSystem grid) {
		int sx = grid.getSizeX();
		int sy = grid.getSizeY();
		if (mesh != null && sx == meshSizeX && sy == meshSizeY) {
			return;
		}
		if (mesh != null) {
			mesh.dispose();
		}
		int vertexCount = sx * sy;
		int indexCount = (sx - 1) * (sy - 1) * 6;
		mesh = new Mesh(false, vertexCount, indexCount, new VertexAttribute(Usage.Position, 3, ShaderProgram.POSITION_ATTRIBUTE), new VertexAttribute(Usage.Generic, 2, "a_rest"));

		short[] indices = new short[indexCount];
		int k = 0;
		for (int y = 0; y < sy - 1; y++) {
			for (int x = 0; x < sx - 1; x++) {
				int i = y * sx + x;
				// Indices above 32767 wrap negative but GL reads them as unsigned
				indices[k++] = (short) i;
				indices[k++] = (short) (i + 1);
				indices[k++] = (short) (i + sx + 1);
				indices[k++] = (short) i;
				indices[k++] = (short) (i + sx + 1);
				indices[k++] = (short) (i + sx);
			}
		}
		mesh.setIndices(indices);
		vertices = new float[vertexCount * FLOATS_PER_VERTEX];
		meshSizeX = sx;
		meshSizeY = sy;
		uploadedStructureVersion = -1;
		uploadedPositionVersion = -1;
	}

	private void upload(GridSystem grid) {
		ensureMesh(grid);
		if (grid == uploadedGrid && grid.getStructureVersion() == uploadedStructureVersion && grid.getPositionVersion() == uploadedPositionVersion) {
			return;
		}
		float[] px = grid.getPosX();
		float[] py = grid.getPosY();
		float[] pz = grid.getPosZ();
		float[] rx = grid.getRestX();
		float[] ry = grid.getRestY();
		float[] v = vertices;
		int n = px.length;
		for (int i = 0, o = 0; i < n; i++, o += FLOATS_PER_VERTEX) {
			v[o] = px[i];
			v[o + 1] = py[i];
			v[o + 2] = pz[i];
			v[o + 3] = rx[i];
			v[o + 4] = ry[i];
		}
		mesh.setVertices(v, 0, n * FLOATS_PER_VERTEX);
		uploadedGrid = grid;
		uploadedStructureVersion = grid.getStructureVersion();
		uploadedPositionVersion = grid.getPositionVersion();
	}

	public void render(OrthographicCamera camera, GridSystem grid, int renderType) {
		if (renderType == GridSystem.RENDER_NONE || grid.getPosX() == null || !shadersOk) {
			return;
		}
		upload(grid);

		Gdx.gl.glEnable(GL20.GL_BLEND);
		ShaderProgram shader;
		if (renderType == GridSystem.RENDER_TEXTURE) {
			shader = textureShader;
			Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE);
			gridTexture.bind(0);
			shader.begin();
			shader.setUniformi("u_texture", 0);
			shader.setUniformf("u_texSize", gridTexture.getWidth(), gridTexture.getHeight());
		} else {
			shader = neonShader;
			Gdx.gl.glBlendFunc(GL20.GL_ONE, GL20.GL_ONE);
			shader.begin();
			Rectangle b = grid.getBounds();
			shader.setUniformf("u_spacing", lineSpacing(grid.getCellWidth()), lineSpacing(grid.getCellHeight()));
			shader.setUniformf("u_major", GridLook.majorEvery);
			shader.setUniformf("u_bounds", b.x, b.y, b.x + b.width, b.y + b.height);
			shader.setUniformf("u_lineWidth", GridLook.lineWidth, GridLook.majorLineWidth);
			shader.setUniformf("u_brightness", GridLook.lineBrightness, GridLook.majorBrightness);
			setColor(shader, "u_lineColor", GridLook.lineColor);
			setColor(shader, "u_majorColor", GridLook.majorColor);
			setColor(shader, "u_excitedColor", GridLook.excitedColor);
			shader.setUniformi("u_wellCount", wellCount);
			shader.setUniformf("u_maxBend", GridLook.lensMaxBend);
			if (wellCount > 0) {
				shader.setUniform4fv("u_wells[0]", wells, 0, wellCount * 4);
				shader.setUniform4fv("u_wellParams[0]", wellParams, 0, wellCount * 4);
			}
		}
		shader.setUniformMatrix("u_projTrans", camera.combined);
		shader.setUniformf("u_center", camera.position.x, camera.position.y);
		shader.setUniformf("u_depth", GridLook.depth);
		shader.setUniformf("u_excitedDistance", GridLook.excitedDistance);
		shader.setUniformf("u_intensity", GridLook.intensity);
		mesh.render(shader, GL20.GL_TRIANGLES);
		shader.end();

		Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
		Gdx.gl.glDisable(GL20.GL_BLEND);
	}

	private static void setColor(ShaderProgram shader, String name, float[] rgb) {
		shader.setUniformf(name, rgb[0], rgb[1], rgb[2]);
	}

	@Override
	public void dispose() {
		if (mesh != null) {
			mesh.dispose();
			mesh = null;
		}
		neonShader.dispose();
		textureShader.dispose();
		gridTexture.dispose();
	}
}
