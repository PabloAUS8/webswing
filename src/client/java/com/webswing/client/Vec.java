package com.webswing.client;

/**
 * Vector 3D mínimo, sin dependencias de Minecraft.
 * Lo usa la física del columpiado para poder probarla por separado del juego.
 */
public record Vec(double x, double y, double z) {

	public static final Vec ZERO = new Vec(0, 0, 0);

	public Vec add(Vec o) {
		return new Vec(x + o.x, y + o.y, z + o.z);
	}

	public Vec sub(Vec o) {
		return new Vec(x - o.x, y - o.y, z - o.z);
	}

	public Vec scale(double s) {
		return new Vec(x * s, y * s, z * s);
	}

	public Vec cross(Vec o) {
		return new Vec(
				y * o.z - z * o.y,
				z * o.x - x * o.z,
				x * o.y - y * o.x);
	}

	public double dot(Vec o) {
		return x * o.x + y * o.y + z * o.z;
	}

	public double length() {
		return Math.sqrt(x * x + y * y + z * z);
	}

	public double horizontalLength() {
		return Math.sqrt(x * x + z * z);
	}

	public Vec normalized() {
		double len = length();
		return len < 1.0E-9 ? ZERO : scale(1.0 / len);
	}
}
