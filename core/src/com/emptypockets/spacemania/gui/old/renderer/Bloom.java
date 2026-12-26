package com.emptypockets.spacemania.gui.old.renderer;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.Pixmap.Format;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.Texture.TextureFilter;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.VertexAttributes.Usage;
import com.badlogic.gdx.graphics.glutils.FrameBuffer;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.utils.Disposable;

/**
 * Neon glow for the game view.
 * <p>
 * The world is drawn into an offscreen buffer; its bright parts are extracted
 * at half resolution, halved twice more (each halving is an exact 2x2 average,
 * so one pixel grid lines don't shimmer), blurred at 1/4 and 1/8 resolution and
 * added back over the scene: a tight glow plus a wide soft one.
 *
 * <pre>
 * bloom.begin();  ...draw the world...  bloom.end(threshold, intensity, passes);
 * </pre>
 */
public class Bloom implements Disposable {
	private static final String VERTEX = "attribute vec4 a_position;\n" //
			+ "attribute vec2 a_texCoord0;\n" //
			+ "varying vec2 v_uv;\n" //
			+ "void main() { v_uv = a_texCoord0; gl_Position = a_position; }\n";

	private static final String HEADER = "#ifdef GL_ES\nprecision mediump float;\n#endif\nvarying vec2 v_uv;\n";

	/** Keeps only what is brighter than the threshold (and halves the size). */
	private static final String THRESHOLD = HEADER //
			+ "uniform sampler2D u_texture;\n" //
			+ "uniform float u_threshold;\n" //
			+ "void main() {\n" //
			+ "  vec3 c = texture2D(u_texture, v_uv).rgb;\n" //
			+ "  float b = max(c.r, max(c.g, c.b));\n" //
			+ "  gl_FragColor = vec4(c * smoothstep(u_threshold, u_threshold + 0.25, b), 1.0);\n" //
			+ "}\n";

	/** One bilinear tap at the centre of each 2x2 block = exact average. */
	private static final String COPY = HEADER //
			+ "uniform sampler2D u_texture;\n" //
			+ "void main() { gl_FragColor = texture2D(u_texture, v_uv); }\n";

	/** 9 tap gaussian using linear sampling (5 fetches) along one direction. */
	private static final String BLUR = HEADER //
			+ "uniform sampler2D u_texture;\n" //
			+ "uniform vec2 u_dir;\n" // texel size * direction
			+ "void main() {\n" //
			+ "  vec3 c = texture2D(u_texture, v_uv).rgb * 0.2270270270;\n" //
			+ "  c += texture2D(u_texture, v_uv + u_dir * 1.3846153846).rgb * 0.3162162162;\n" //
			+ "  c += texture2D(u_texture, v_uv - u_dir * 1.3846153846).rgb * 0.3162162162;\n" //
			+ "  c += texture2D(u_texture, v_uv + u_dir * 3.2307692308).rgb * 0.0702702703;\n" //
			+ "  c += texture2D(u_texture, v_uv - u_dir * 3.2307692308).rgb * 0.0702702703;\n" //
			+ "  gl_FragColor = vec4(c, 1.0);\n" //
			+ "}\n";

	private static final String COMBINE = HEADER //
			+ "uniform sampler2D u_scene;\n" //
			+ "uniform sampler2D u_glowNear;\n" //
			+ "uniform sampler2D u_glowFar;\n" //
			+ "uniform float u_intensity;\n" //
			+ "void main() {\n" //
			+ "  vec3 c = texture2D(u_scene, v_uv).rgb;\n" //
			+ "  vec3 g = texture2D(u_glowNear, v_uv).rgb * 0.6 + texture2D(u_glowFar, v_uv).rgb * 0.8;\n" //
			+ "  gl_FragColor = vec4(c + g * u_intensity, 1.0);\n" //
			+ "}\n";

	private final Mesh quad;
	private final ShaderProgram threshold, copy, blur, combine;
	private FrameBuffer scene, half, quarter, quarterTmp, eighth, eighthTmp;
	private int width = -1, height = -1;
	private boolean ok = true;
	private boolean active = false;

	public Bloom() {
		ShaderProgram.pedantic = false;
		threshold = compile(THRESHOLD);
		copy = compile(COPY);
		blur = compile(BLUR);
		combine = compile(COMBINE);

		quad = new Mesh(true, 4, 6, new VertexAttribute(Usage.Position, 2, ShaderProgram.POSITION_ATTRIBUTE), new VertexAttribute(Usage.TextureCoordinates, 2, ShaderProgram.TEXCOORD_ATTRIBUTE + "0"));
		quad.setVertices(new float[] { -1, -1, 0, 0, 1, -1, 1, 0, 1, 1, 1, 1, -1, 1, 0, 1 });
		quad.setIndices(new short[] { 0, 1, 2, 2, 3, 0 });
	}

	private ShaderProgram compile(String fragment) {
		ShaderProgram p = new ShaderProgram(VERTEX, fragment);
		if (!p.isCompiled()) {
			Gdx.app.error("Bloom", "Shader failed: " + p.getLog());
			ok = false;
		}
		return p;
	}

	public boolean isAvailable() {
		return ok;
	}

	private void ensureBuffers() {
		int w = Gdx.graphics.getWidth();
		int h = Gdx.graphics.getHeight();
		if (w == width && h == height && scene != null) {
			return;
		}
		disposeBuffers();
		width = w;
		height = h;
		scene = buffer(w, h);
		half = buffer(w / 2, h / 2);
		quarter = buffer(w / 4, h / 4);
		quarterTmp = buffer(w / 4, h / 4);
		eighth = buffer(w / 8, h / 8);
		eighthTmp = buffer(w / 8, h / 8);
	}

	private static FrameBuffer buffer(int w, int h) {
		FrameBuffer fb = new FrameBuffer(Format.RGBA8888, Math.max(1, w), Math.max(1, h), false);
		fb.getColorBufferTexture().setFilter(TextureFilter.Linear, TextureFilter.Linear);
		return fb;
	}

	/** Redirects drawing into the offscreen scene buffer. */
	public void begin() {
		if (!ok || Gdx.graphics.getWidth() < 8 || Gdx.graphics.getHeight() < 8) {
			active = false;
			return;
		}
		ensureBuffers();
		scene.begin();
		Gdx.gl.glClearColor(0, 0, 0, 1);
		Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
		active = true;
	}

	/** Builds the glow and draws scene + glow to the screen. */
	public void end(float thresholdValue, float intensity, int passes) {
		if (!active) {
			return;
		}
		active = false;
		scene.end();
		Gdx.gl.glDisable(GL20.GL_BLEND);

		// Bright pass at half size, then halve twice
		threshold.begin();
		threshold.setUniformf("u_threshold", thresholdValue);
		pass(threshold, scene.getColorBufferTexture(), half);
		threshold.end();
		copy.begin();
		pass(copy, half.getColorBufferTexture(), quarter);
		pass(copy, quarter.getColorBufferTexture(), eighth);
		copy.end();

		// Blur both levels
		blur.begin();
		for (int i = 0; i < Math.max(1, passes); i++) {
			blurPass(quarter, quarterTmp);
			blurPass(eighth, eighthTmp);
		}
		blur.end();

		// Composite to the screen
		Gdx.gl.glViewport(0, 0, Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
		eighth.getColorBufferTexture().bind(2);
		quarter.getColorBufferTexture().bind(1);
		scene.getColorBufferTexture().bind(0);
		combine.begin();
		combine.setUniformi("u_scene", 0);
		combine.setUniformi("u_glowNear", 1);
		combine.setUniformi("u_glowFar", 2);
		combine.setUniformf("u_intensity", intensity);
		quad.render(combine, GL20.GL_TRIANGLES);
		combine.end();
	}

	private void blurPass(FrameBuffer target, FrameBuffer tmp) {
		float tx = 1f / target.getWidth();
		float ty = 1f / target.getHeight();
		blur.setUniformf("u_dir", tx, 0);
		pass(blur, target.getColorBufferTexture(), tmp);
		blur.setUniformf("u_dir", 0, ty);
		pass(blur, tmp.getColorBufferTexture(), target);
	}

	private void pass(ShaderProgram shader, Texture source, FrameBuffer target) {
		target.begin();
		source.bind(0);
		shader.setUniformi("u_texture", 0);
		quad.render(shader, GL20.GL_TRIANGLES);
		target.end();
	}

	private void disposeBuffers() {
		FrameBuffer[] all = { scene, half, quarter, quarterTmp, eighth, eighthTmp };
		for (FrameBuffer fb : all) {
			if (fb != null) {
				fb.dispose();
			}
		}
		scene = half = quarter = quarterTmp = eighth = eighthTmp = null;
	}

	@Override
	public void dispose() {
		disposeBuffers();
		quad.dispose();
		threshold.dispose();
		copy.dispose();
		blur.dispose();
		combine.dispose();
	}
}
