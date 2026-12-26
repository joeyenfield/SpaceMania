package com.emptypockets.spacemania.gui.old.renderer.engine;

/**
 * How the space grid looks. Plain static settings so the "gridfx" console
 * command (and the control API) can tune them while the game runs.
 */
public class GridLook {
	// Space bending around bullets (drawn per pixel in the grid shader)
	public static float lensStrength = 0.9f;
	/** World units: how far around a bullet space visibly bends. */
	public static float lensRadius = 70f;
	/** Seconds of travel the bend trails behind a bullet. */
	public static float lensTrail = 0.03f;
	/** Most space can bend in total around a cluster of bullets (world units). */
	public static float lensMaxBend = 30f;
	/** Extra line brightness near a bullet. */
	public static float lensGlow = 0.5f;
	/** The player's ship bends space too (0 to turn off). */
	public static float shipLensStrength = 0.6f;
	public static float shipLensRadius = 110f;

	// Lines
	/** World units between grid lines. */
	public static float lineSpacing = 40f;
	public static float majorEvery = 4f;
	/** Pixels. */
	public static float lineWidth = 1.0f;
	public static float majorLineWidth = 1.6f;
	public static float lineBrightness = 0.32f;
	public static float majorBrightness = 0.75f;
	/** World units of grid movement for full "excited" colour. */
	public static float excitedDistance = 70f;
	public static float intensity = 1f;

	// Colours (linear RGB)
	public static float[] lineColor = { 0.10f, 0.14f, 0.62f };
	public static float[] majorColor = { 0.20f, 0.35f, 0.95f };
	public static float[] excitedColor = { 0.45f, 0.80f, 1.0f };

	/** Perspective depth for nodes pushed in / out of the screen (world units). */
	public static float depth = 1400f;

	// Bloom (whole game view)
	public static boolean bloom = true;
	public static float bloomThreshold = 0.2f;
	public static float bloomIntensity = 1.3f;
	public static int bloomPasses = 2;
}
