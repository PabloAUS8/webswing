package com.webswing.client;

import com.zigythebird.playeranim.api.PlayerAnimationAccess;
import com.zigythebird.playeranimcore.animation.layered.IAnimation;
import com.zigythebird.playeranimcore.bones.PlayerAnimBone;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

/**
 * Animación calculada en tiempo real (no hay poses fijas): el cuerpo se alinea con la telaraña,
 * se inclina según hacia dónde te movés, las piernas se arrastran con la velocidad y las
 * acrobacias giran el cuerpo de forma continua. Cada cuadro se suaviza, así no hay saltos.
 *
 * Convenciones comprobadas en el juego (ángulos en grados, en el sistema del modelo):
 *  - brazo x negativo = adelante/arriba, x positivo = atrás
 *  - brazo derecho z positivo = afuera si cuelga; con el brazo arriba, z positivo = hacia adentro
 *  - pierna x positivo = hacia atrás
 *  - cuerpo x positivo = inclina hacia adelante; cabeza x negativo = mira arriba
 */
public final class SwingProcedural {

	public enum Kind { NONE, SWING, CARRY, ZIP }

	public enum Trick {
		FRONT_FLIP(360, 0, 0, 0.70, true),
		BACK_FLIP(-360, 0, 0, 0.70, true),
		DOUBLE_FRONT(720, 0, 0, 1.05, true),
		ROLL_LEFT(0, 0, -360, 0.70, true),
		ROLL_RIGHT(0, 0, 360, 0.70, true),
		SPIN(0, 360, 0, 0.65, false),
		FRONT_TWIST(360, 360, 0, 0.85, true),
		BACK_TWIST(-360, -360, 0, 0.85, true),
		DOUBLE_BACK(-720, 0, 0, 1.05, true),
		CARTWHEEL_FLIP(360, 0, 360, 0.90, true),
		TRIPLE_SPIN(0, 1080, 0, 0.95, false);

		final double x;
		final double y;
		final double z;
		final double seconds;
		final boolean tuck;

		Trick(double x, double y, double z, double seconds, boolean tuck) {
			this.x = x;
			this.y = y;
			this.z = z;
			this.seconds = seconds;
			this.tuck = tuck;
		}
	}

	// Índices de los valores animados.
	private static final int BX = 0, BY = 1, BZ = 2, RAX = 3, RAZ = 4, LAX = 5, LAZ = 6,
			RLX = 7, RLZ = 8, LLX = 9, LLZ = 10, HX = 11, N = 12;

	private static final float[] target = new float[N];
	private static final float[] cur = new float[N];

	private static volatile Kind kind = Kind.NONE;
	private static volatile boolean webRight = true;
	private static volatile boolean gripped = false;
	/** 0..1 según la velocidad; hace que las piernas y la cabeza se muevan más cuanto más rápido vas. */
	private static volatile double energy = 0;
	private static boolean layerOn = false;
	private static long layerOffAtNanos = 0;
	private static long lastFrameNanos = 0;

	private static volatile Trick trick = null;
	private static volatile long trickStartNanos = 0;
	private static double trickProgress = 0;

	private static final long FADE_OUT_NANOS = 350_000_000L;

	private SwingProcedural() {
	}

	// ------------------------------------------------------------------
	// Registro de la capa
	// ------------------------------------------------------------------

	public static void register() {
		PlayerAnimationAccess.REGISTER_ANIMATION_EVENT.register((avatar, manager) -> {
			final Object owner = avatar;
			manager.addAnimLayer(1600, new Layer(owner));
		});
	}

	private static final class Layer implements IAnimation {
		private final Object owner;

		Layer(Object owner) {
			this.owner = owner;
		}

		private boolean isLocal() {
			if (owner instanceof Entity e) {
				return e == Minecraft.getInstance().player;
			}
			return true;
		}

		public boolean isActive() {
			return isLocal() && isOn();
		}

		public void get3DTransform(PlayerAnimBone bone) {
			if (!isLocal()) {
				return;
			}
			frameUpdate();
			apply(bone);
		}
	}

	private static boolean isOn() {
		if (kind != Kind.NONE) {
			return true;
		}
		return layerOn && (System.nanoTime() - layerOffAtNanos) < FADE_OUT_NANOS;
	}

	// ------------------------------------------------------------------
	// Objetivos (se actualizan en cada tick del juego)
	// ------------------------------------------------------------------

	/** Se llama una vez por tick. Calcula hacia dónde debe ir cada parte del cuerpo. */
	public static void tick(Kind newKind, Vec playerPos, double bodyYawDeg, Vec velocity, Vec anchor,
			boolean webOnRight, int ticksInMode, int launchTicks) {
		if (newKind == Kind.NONE) {
			if (kind != Kind.NONE) {
				layerOffAtNanos = System.nanoTime();
			}
			kind = Kind.NONE;
			trick = null;
			for (int i = 0; i < N; i++) {
				target[i] = 0;
			}
			return;
		}
		if (kind == Kind.NONE) {
			// Arranca desde la pose neutra.
			for (int i = 0; i < N; i++) {
				cur[i] = 0;
			}
			lastFrameNanos = System.nanoTime();
		}
		kind = newKind;
		layerOn = true;
		webRight = webOnRight;

		double yaw = Math.toRadians(bodyYawDeg);
		Vec fwd = new Vec(-Math.sin(yaw), 0, Math.cos(yaw));
		Vec right = new Vec(-Math.cos(yaw), 0, -Math.sin(yaw));
		double speed = velocity.length();
		double sf = clamp(speed / 1.4, 0, 1);
		energy = sf;
		double vr = velocity.dot(right);
		double h = velocity.horizontalLength();

		float side = webOnRight ? 1f : -1f;

		if (newKind == Kind.SWING) {
			Vec center = playerPos.add(new Vec(0, 0.9, 0));
			Vec u = anchor.sub(center).normalized();
			double uf = u.dot(fwd);
			double ur = u.dot(right);
			double uy = Math.max(0.05, u.y());
			double pitch = clamp(Math.toDegrees(Math.atan2(uf, uy)), -75, 75);
			double roll = clamp(-Math.toDegrees(Math.atan2(ur, uy)), -75, 75);
			gripped = ticksInMode >= 8;
			// Un poco de estiramiento extra al ir rápido y un giro leve del torso hacia el lado del giro.
			target[BX] = (float) clamp(pitch + 8 * sf * Math.signum(pitch == 0 ? 1 : pitch), -80, 80);
			target[BY] = (float) clamp(-roll * 0.18, -14, 14);
			target[BZ] = (float) roll;

			// Brazo del lado de la telaraña siempre arriba; el otro se suma al agarrar con las dos manos.
			float armUpX = -168f;
			float armIn = 24f;
			float webX = armUpX;
			float webZ = armIn * side;
			float otherX = gripped ? armUpX : 24f;
			float otherZ = gripped ? -armIn * side : 10f * side;
			if (webOnRight) {
				target[RAX] = webX;
				target[RAZ] = webZ;
				target[LAX] = otherX;
				target[LAZ] = otherZ;
			} else {
				target[LAX] = webX;
				target[LAZ] = webZ;
				target[RAX] = otherX;
				target[RAZ] = otherZ;
			}

			// Piernas: se arrastran hacia atrás con la velocidad y hacia el lado contrario al que te movés.
			float trail = (float) (8 + 30 * sf);
			float lateralTrail = (float) clamp(-vr / 0.4, -1, 1) * 16f;
			target[RLX] = trail;
			target[LLX] = trail + 8f;
			target[RLZ] = lateralTrail;
			target[LLZ] = lateralTrail;
			target[HX] = (float) -(12 + 22 * sf);
		} else if (newKind == Kind.ZIP) {
			gripped = false;
			// Zip: cabeza primero hacia donde vas, las dos manos estiradas hacia adelante.
			double lean = clamp(90 - Math.toDegrees(Math.atan2(velocity.y(), Math.max(0.02, h))), 15, 150);
			target[BX] = (float) lean;
			target[BY] = 0;
			target[BZ] = (float) clamp(-vr * 30, -20, 20);
			target[RAX] = -172f;
			target[LAX] = -172f;
			target[RAZ] = 10f;
			target[LAZ] = -10f;
			target[RLX] = 26f;
			target[LLX] = 34f;
			target[RLZ] = 3f;
			target[LLZ] = -3f;
			target[HX] = (float) -clamp(lean * 0.6, 0, 80);
		} else {
			gripped = false;
			// Vuelo: el cuerpo se alinea con la dirección en que te movés (cabeza primero).
			double lean = clamp(90 - Math.toDegrees(Math.atan2(velocity.y(), Math.max(0.02, h))), 15, 140);
			target[BX] = (float) lean;
			target[BY] = 0;
			target[BZ] = (float) clamp(-vr * 40, -25, 25);
			boolean launching = launchTicks > 0;
			if (launching) {
				target[RAX] = -150f;
				target[LAX] = -150f;
				target[RAZ] = 22f;
				target[LAZ] = -22f;
			} else {
				float armX = (float) (-35 + 73 * sf);
				float armZ = (float) (65 - 57 * sf);
				target[RAX] = armX;
				target[LAX] = armX;
				target[RAZ] = armZ;
				target[LAZ] = -armZ;
			}
			float legX = (float) (4 + 22 * sf);
			float legZ = (float) (18 - 14 * sf);
			target[RLX] = legX;
			target[LLX] = legX + 6f;
			target[RLZ] = legZ;
			target[LLZ] = -legZ;
			target[HX] = (float) -clamp(lean * 0.6, 0, 70);
		}
	}

	public static void startTrick(Trick t) {
		trickStartNanos = System.nanoTime();
		trickProgress = 0;
		trick = t;
	}

	public static void cancelTrick() {
		trick = null;
	}

	public static boolean isTricking() {
		return trick != null;
	}

	// ------------------------------------------------------------------
	// Cada cuadro de render
	// ------------------------------------------------------------------

	private static void frameUpdate() {
		long now = System.nanoTime();
		if (now - lastFrameNanos < 1_500_000L) {
			return; // ya se actualizó en este cuadro (se llama una vez por hueso)
		}
		double dt = Math.min(0.1, (now - lastFrameNanos) / 1.0e9);
		lastFrameNanos = now;

		double rate = kind == Kind.NONE ? 9.0 : 11.0;
		float a = (float) (1 - Math.exp(-rate * dt));
		for (int i = 0; i < N; i++) {
			cur[i] += (target[i] - cur[i]) * a;
		}

		Trick t = trick;
		if (t != null) {
			double p = (now - trickStartNanos) / 1.0e9 / t.seconds;
			if (p >= 1.0) {
				trick = null;
				trickProgress = 0;
			} else {
				trickProgress = p;
			}
		}
	}

	private static double ease(double p) {
		return p * p * (3 - 2 * p);
	}

	private static void apply(PlayerAnimBone bone) {
		String name = bone.getName();
		double bx = cur[BX];
		double by = cur[BY];
		double bz = cur[BZ];
		double tuck = 0;
		Trick t = trick;
		if (t != null) {
			double e = ease(trickProgress);
			bx += t.x * e;
			by += t.y * e;
			bz += t.z * e;
			if (t.tuck) {
				tuck = Math.sin(Math.PI * trickProgress);
				tuck = Math.pow(tuck, 0.6);
			}
		}
		switch (name) {
			case "body" -> set(bone, bx, by, bz);
			case "head" -> set(bone, cur[HX] + 14 * tuck + live(0.9, 1.2) * 2.5, live(0.5, 0.0) * 4.0, 0);
			case "right_arm" -> set(bone, cur[RAX] - 70 * tuck, 0, cur[RAZ] - 12 * tuck);
			case "left_arm" -> set(bone, cur[LAX] - 70 * tuck, 0, cur[LAZ] + 12 * tuck);
			case "right_leg" -> set(bone, cur[RLX] - 95 * tuck + live(5.6, 0.0) * 7, 0, cur[RLZ] + live(3.1, 0.7) * 3);
			case "left_leg" -> set(bone, cur[LLX] - 100 * tuck + live(5.6, Math.PI) * 7, 0, cur[LLZ] + live(3.1, 2.2) * 3);
			default -> {
			}
		}
	}

	/** Oscilación suave que crece con la velocidad (las piernas "corren" en el aire y la cabeza se mece). */
	private static double live(double hz, double phase) {
		if (kind == Kind.NONE) {
			return 0;
		}
		double t = System.nanoTime() / 1.0e9;
		return Math.sin(t * hz + phase) * energy;
	}

	private static void set(PlayerAnimBone bone, double x, double y, double z) {
		bone.rotation.x = (float) Math.toRadians(x);
		bone.rotation.y = (float) Math.toRadians(y);
		bone.rotation.z = (float) Math.toRadians(z);
	}

	// ------------------------------------------------------------------
	// Dónde queda la mano (para que la telaraña salga de ahí)
	// ------------------------------------------------------------------

	/** Posición de la mano en el mundo (o el punto medio de las dos si ya agarraste con ambas). */
	public static Vec handWorld(Vec feet, double bodyYawDeg, boolean rightHand) {
		double px = 0.0586; // bloques por pixel del modelo
		double len = 12 * px;
		Vec a = handLocal(true, len, px);
		Vec b = handLocal(false, len, px);
		Vec local = gripped ? a.add(b).scale(0.5) : (rightHand ? a : b);
		// Giro del cuerpo alrededor de la cadera.
		double hipUp = 12 * px;
		double rx = Math.toRadians(cur[BX]);
		double rz = Math.toRadians(cur[BZ]);
		double r = local.x();
		double u = local.y() - hipUp;
		double f = local.z();
		double f2 = f * Math.cos(rx) + u * Math.sin(rx);
		double u2 = u * Math.cos(rx) - f * Math.sin(rx);
		double r2 = r * Math.cos(rz) - u2 * Math.sin(rz);
		double u3 = u2 * Math.cos(rz) + r * Math.sin(rz);
		// Al mundo.
		double yaw = Math.toRadians(bodyYawDeg);
		double rightX = -Math.cos(yaw);
		double rightZ = -Math.sin(yaw);
		double fwdX = -Math.sin(yaw);
		double fwdZ = Math.cos(yaw);
		return new Vec(
				feet.x() + rightX * r2 + fwdX * f2,
				feet.y() + hipUp + u3,
				feet.z() + rightZ * r2 + fwdZ * f2);
	}

	/** Mano en el sistema del cuerpo: (derecha, arriba, adelante). */
	private static Vec handLocal(boolean rightArm, double len, double px) {
		double ax = Math.toRadians(rightArm ? cur[RAX] : cur[LAX]);
		double az = Math.toRadians(rightArm ? cur[RAZ] : cur[LAZ]);
		double upVec = -Math.cos(ax);
		double fwdVec = -Math.sin(ax);
		double outward = -upVec * Math.sin(az);
		double side = rightArm ? 1.0 : -1.0;
		double r = side * (5 * px + len * outward);
		double u = 22 * px + len * upVec * Math.cos(az);
		double f = len * fwdVec;
		return new Vec(r, u, f);
	}

	/** Posición de una mano concreta (sin promediar), para el zip con las dos manos. */
	public static Vec handWorldSingle(Vec feet, double bodyYawDeg, boolean rightHand) {
		boolean was = gripped;
		gripped = false;
		Vec v = handWorld(feet, bodyYawDeg, rightHand);
		gripped = was;
		return v;
	}

	public static boolean isGripped() {
		return gripped;
	}

	private static double clamp(double v, double lo, double hi) {
		return Math.max(lo, Math.min(hi, v));
	}
}
