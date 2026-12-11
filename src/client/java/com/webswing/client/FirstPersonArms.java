package com.webswing.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Brazos en primera persona, dibujados con código propio (sin tocar el código de Minecraft):
 * cada brazo es una caja con la skin del jugador que apunta desde el hombro hacia la telaraña.
 * La idea general (hombro fijo en pantalla + brazo que apunta al objetivo) la tomé de estudiar
 * cómo lo resuelven otros mods; el código es propio.
 */
public final class FirstPersonArms {

	/** Hombro en el espacio de la cámara: derecha, abajo, adelante (en bloques). */
	private static final double SHOULDER_RIGHT = 0.42;
	private static final double SHOULDER_DOWN = 0.46;
	private static final double SHOULDER_FORWARD = 0.55;
	/** Largo del brazo (12 píxeles de skin = 0,75 bloques, a escala 0,8). */
	public static final double ARM_LENGTH = 0.75;
	private static final double ARM_HALF_WIDTH = 0.07;

	private static final Identifier FALLBACK_SKIN =
			Identifier.fromNamespaceAndPath("minecraft", "textures/entity/player/wide/steve.png");

	private FirstPersonArms() {
	}

	/** Cámara en espacio mundo: posición del ojo y base (adelante, derecha, arriba). */
	public record View(Vec eye, Vec forward, Vec right, Vec up) {
	}

	public static View view(LocalPlayer player, float partial) {
		Vec3 eye = player.getEyePosition(partial);
		Vec3 f = player.getViewVector(partial);
		Vec forward = new Vec(f.x, f.y, f.z).normalized();
		Vec right = forward.cross(new Vec(0, 1, 0)).normalized();
		Vec up = right.cross(forward).normalized();
		return new View(new Vec(eye.x, eye.y, eye.z), forward, right, up);
	}

	public static Vec shoulder(View v, boolean rightArm) {
		double side = rightArm ? 1.0 : -1.0;
		return v.eye()
				.add(v.right().scale(SHOULDER_RIGHT * side))
				.add(v.up().scale(-SHOULDER_DOWN))
				.add(v.forward().scale(SHOULDER_FORWARD));
	}

	/** Punta de la mano apuntando hacia el objetivo, con el largo normal del brazo. */
	public static Vec handTip(View v, boolean rightArm, Vec target) {
		Vec s = shoulder(v, rightArm);
		return s.add(target.sub(s).normalized().scale(ARM_LENGTH));
	}

	/**
	 * Punto donde se juntan las dos manos al agarrar la telaraña: delante tuyo, un poco hacia
	 * el lado de la mano que la lanzó y hacia donde está el anclaje.
	 */
	/**
	 * Dirección hacia el anclaje, limitada a un cono delante de la cámara (unos 35 grados), para que
	 * los brazos no se abran ni se estiren cuando el anclaje queda muy a un costado o arriba.
	 */
	public static Vec clampedDirection(View v, Vec anchor) {
		Vec d = anchor.sub(v.eye()).normalized();
		double cos = d.dot(v.forward());
		double limit = 0.82;
		if (cos >= limit) {
			return d;
		}
		Vec lateral = d.sub(v.forward().scale(cos));
		if (lateral.length() < 1.0E-6) {
			return v.forward();
		}
		double sin = Math.sqrt(1 - limit * limit);
		return v.forward().scale(limit).add(lateral.normalized().scale(sin)).normalized();
	}

	/** Un punto lejano en la dirección (limitada) del anclaje, para apuntar el brazo de lanzamiento. */
	public static Vec aimPoint(View v, Vec anchor) {
		return v.eye().add(clampedDirection(v, anchor).scale(10.0));
	}

	/**
	 * Punto donde se juntan las dos manos al agarrar la telaraña: delante tuyo, un poco hacia
	 * el lado de la mano que la lanzó y en la dirección (limitada) del anclaje.
	 */
	public static Vec gripPoint(View v, boolean webRight, Vec anchor) {
		double side = webRight ? 1.0 : -1.0;
		return v.eye()
				.add(clampedDirection(v, anchor).scale(1.0))
				.add(v.right().scale(0.1 * side))
				.add(v.up().scale(-0.18));
	}

	/** Largo con el que el brazo llega justo hasta el punto (con un tope razonable). */
	public static double reachTo(View v, boolean rightArm, Vec point) {
		return Math.min(1.3, point.sub(shoulder(v, rightArm)).length());
	}

	public static Identifier skin(LocalPlayer player) {
		try {
			return player.getSkin().body().texturePath();
		} catch (RuntimeException e) {
			return FALLBACK_SKIN;
		}
	}

	/**
	 * Dibuja un brazo: caja de 4x12x4 píxeles de skin desde el hombro hacia el objetivo.
	 * Las coordenadas ya deben estar relativas a la cámara (el que llama hace la traducción).
	 */
	public static void drawArm(VertexConsumer consumer, PoseStack.Pose pose, View v, boolean rightArm, Vec target,
			double length) {
		Vec s = shoulder(v, rightArm);
		Vec dir = target.sub(s).normalized();
		Vec u = dir.cross(v.forward());
		if (u.length() < 1.0E-4) {
			u = dir.cross(v.up());
		}
		u = u.normalized().scale(ARM_HALF_WIDTH);
		Vec w = dir.cross(u).normalized().scale(ARM_HALF_WIDTH);
		Vec end = s.add(dir.scale(length));

		// Cuatro esquinas del hombro y de la mano.
		Vec s0 = s.sub(u).sub(w);
		Vec s1 = s.add(u).sub(w);
		Vec s2 = s.add(u).add(w);
		Vec s3 = s.sub(u).add(w);
		Vec e0 = end.sub(u).sub(w);
		Vec e1 = end.add(u).sub(w);
		Vec e2 = end.add(u).add(w);
		Vec e3 = end.sub(u).add(w);

		// Región de la skin: brazo derecho en (40,16), izquierdo en (32,48).
		float ox = rightArm ? 40f : 32f;
		float oy = rightArm ? 16f : 48f;
		// Lados: franjas de 4 px de ancho; de v=oy+4 (hombro) a v=oy+16 (mano).
		quad(consumer, pose, s0, s1, e1, e0, ox + 4, oy + 4, ox + 8, oy + 16);
		quad(consumer, pose, s1, s2, e2, e1, ox + 8, oy + 4, ox + 12, oy + 16);
		quad(consumer, pose, s2, s3, e3, e2, ox + 12, oy + 4, ox + 16, oy + 16);
		quad(consumer, pose, s3, s0, e0, e3, ox, oy + 4, ox + 4, oy + 16);
		// Extremo de la mano.
		quad(consumer, pose, e0, e1, e2, e3, ox + 8, oy, ox + 12, oy + 4);
	}

	/** Un cuadrado con las dos orientaciones, para que se vea sin importar el sentido de las caras. */
	private static void quad(VertexConsumer c, PoseStack.Pose pose, Vec a, Vec b, Vec d, Vec e,
			float u0, float v0, float u1, float v1) {
		Vec n = b.sub(a).cross(e.sub(a)).normalized();
		vertex(c, pose, a, u0, v0, n);
		vertex(c, pose, b, u1, v0, n);
		vertex(c, pose, d, u1, v1, n);
		vertex(c, pose, e, u0, v1, n);
		Vec m = n.scale(-1);
		vertex(c, pose, e, u0, v1, m);
		vertex(c, pose, d, u1, v1, m);
		vertex(c, pose, b, u1, v0, m);
		vertex(c, pose, a, u0, v0, m);
	}

	private static void vertex(VertexConsumer c, PoseStack.Pose pose, Vec p, float u, float v, Vec n) {
		c.addVertex(pose, (float) p.x(), (float) p.y(), (float) p.z())
				.setColor(255, 255, 255, 255)
				.setUv(u / 64f, v / 64f)
				.setOverlay(OverlayTexture.NO_OVERLAY)
				.setLight(0xF000F0)
				.setNormal(pose, (float) n.x(), (float) n.y(), (float) n.z());
	}

	public static boolean isFirstPerson() {
		return Minecraft.getInstance().options.getCameraType().isFirstPerson();
	}

	static double lerp(float t, double a, double b) {
		return Mth.lerp(t, a, b);
	}
}
