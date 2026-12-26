package com.emptypockets.spacemania.network.old.client.commands.settings;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.LinkedHashMap;
import java.util.Map;

import com.emptypockets.spacemania.gui.old.renderer.engine.GridLook;
import com.emptypockets.spacemania.network.old.client.ClientManager;
import com.emptypockets.spacemania.network.old.client.GridEffects;
import com.emptypockets.spacemania.network.old.client.commands.ClientCommand;
import com.emptypockets.spacemania.network.old.engine.grid.GridSystem;

/**
 * Tunes the space grid while the game runs.
 *
 * <pre>
 * gridfx                    list every setting and its value
 * gridfx name value         change one (e.g. gridfx lensStrength 1.4)
 * gridfx name r,g,b         change a colour
 * gridfx defaults           put everything back
 * gridfx test kill|death|spawn [x y]   set off an effect at the ship (or x y)
 * </pre>
 *
 * Settings come from GridLook (looks), GridEffects (what pushes the grid) and
 * GridSystem (spring physics).
 */
public class ClientGridFxCommand extends ClientCommand {
	private static final Class<?>[] TARGETS = { GridLook.class, GridEffects.class, GridSystem.class };
	private final Map<Field, Object> defaults = new LinkedHashMap<Field, Object>();

	public ClientGridFxCommand(ClientManager client) {
		super("gridfx", client);
		setDescription("Tune the space grid : gridfx [name value | defaults]");
		for (Field f : fields()) {
			try {
				Object v = f.get(null);
				defaults.put(f, v instanceof float[] ? ((float[]) v).clone() : v);
			} catch (IllegalAccessException ignored) {
			}
		}
	}

	private static java.util.List<Field> fields() {
		java.util.List<Field> result = new java.util.ArrayList<Field>();
		for (Class<?> target : TARGETS) {
			for (Field f : target.getDeclaredFields()) {
				int m = f.getModifiers();
				Class<?> t = f.getType();
				if (Modifier.isPublic(m) && Modifier.isStatic(m) && !Modifier.isFinal(m) && (t == float.class || t == int.class || t == boolean.class || t == float[].class)) {
					result.add(f);
				}
			}
		}
		return result;
	}

	@Override
	public void exec(String args) {
		String[] parts = args == null ? new String[0] : args.trim().split("\\s+");
		try {
			if (parts.length == 0 || parts[0].isEmpty()) {
				for (Field f : fields()) {
					getConsole().println(f.getDeclaringClass().getSimpleName() + "." + f.getName() + " = " + format(f.get(null)));
				}
			} else if (parts[0].equalsIgnoreCase("test")) {
				// gridfx test kill|death|spawn [x y] : fire an effect at the ship (or x y)
				if (client.getEngine() == null) {
					getConsole().println("No game running");
					return;
				}
				float x = 0, y = 0;
				if (parts.length >= 4) {
					x = Float.parseFloat(parts[2]);
					y = Float.parseFloat(parts[3]);
				} else if (client.getMyEntity() != null) {
					x = client.getMyEntity().getPos().x;
					y = client.getMyEntity().getPos().y;
				}
				String kind = parts.length >= 2 ? parts[1].toLowerCase() : "kill";
				client.getEngine().getGridEffects().test(kind, x, y);
				getConsole().println("Grid " + kind + " at " + (int) x + "," + (int) y);
			} else if (parts[0].equalsIgnoreCase("defaults")) {
				for (Map.Entry<Field, Object> e : defaults.entrySet()) {
					Object v = e.getValue();
					e.getKey().set(null, v instanceof float[] ? ((float[]) v).clone() : v);
				}
				getConsole().println("Grid settings reset");
			} else if (parts.length == 2) {
				Field f = find(parts[0]);
				if (f == null) {
					getConsole().println("Unknown grid setting " + parts[0] + " (type gridfx to list them)");
					return;
				}
				f.set(null, parse(f.getType(), parts[1]));
				getConsole().println(f.getName() + " = " + format(f.get(null)));
			} else {
				getConsole().println("Usage: gridfx | gridfx name value | gridfx defaults");
			}
		} catch (Exception e) {
			getConsole().println("Error : " + e);
		}
	}

	private Field find(String name) {
		for (Field f : fields()) {
			if (f.getName().equalsIgnoreCase(name)) {
				return f;
			}
		}
		return null;
	}

	private static Object parse(Class<?> type, String value) {
		if (type == float.class) {
			return Float.parseFloat(value);
		} else if (type == int.class) {
			return Integer.parseInt(value);
		} else if (type == boolean.class) {
			return value.equals("1") || Boolean.parseBoolean(value) || value.equalsIgnoreCase("on");
		}
		String[] rgb = value.split(",");
		float[] result = new float[rgb.length];
		for (int i = 0; i < rgb.length; i++) {
			result[i] = Float.parseFloat(rgb[i]);
		}
		return result;
	}

	private static String format(Object v) {
		if (v instanceof float[]) {
			float[] a = (float[]) v;
			StringBuilder sb = new StringBuilder();
			for (int i = 0; i < a.length; i++) {
				sb.append(i == 0 ? "" : ",").append(a[i]);
			}
			return sb.toString();
		}
		return String.valueOf(v);
	}
}
