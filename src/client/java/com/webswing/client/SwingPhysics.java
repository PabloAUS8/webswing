package com.webswing.client;

/**
 * Física del columpiado: un péndulo con cuerda, más una fase de "inercia"
 * después de soltarse.
 *
 * Todas las velocidades están en bloques por tick (Minecraft corre a 20 ticks por segundo).
 *
 * Idea central: Minecraft aplica su propia fricción del aire y gravedad cada tick, y esa
 * fricción (9% horizontal por tick) mataría el impulso del columpio. Por eso, al final de
 * cada tick "deshacemos" lo que hizo el juego, aplicamos nuestra propia física y le
 * devolvemos al juego la velocidad resultante.
 *
 * Todos los números ajustables están arriba, para que se pueda afinar la sensación
 * sin tocar la lógica.
 */
public final class SwingPhysics {

	// ---- Constantes de la física normal de Minecraft (aire). No tocar. ----
	public static final double VANILLA_HORIZONTAL_DRAG = 0.91;
	public static final double VANILLA_VERTICAL_DRAG = 0.98;
	public static final double VANILLA_GRAVITY = 0.08;

	// ---- Ajustes de sensación (probá cambiarlos de a uno) ----
	/** Gravedad durante el columpio y la inercia. */
	public static final double GRAVITY = 0.08;
	/** Fricción del aire en el columpio. 1.0 = sin pérdida. */
	public static final double SWING_AIR_DRAG = 0.997;
	/** Fricción del aire en la fase de inercia posterior a soltarse. */
	public static final double CARRY_AIR_DRAG = 0.985;
	/** Empujón extra hacia adelante mientras bajás en el arco (te da velocidad al columpiarte). */
	public static final double PUMP = 0.010;
	/** Velocidad máxima en bloques por tick (1.8 = 36 bloques por segundo). */
	public static final double MAX_SPEED = 1.8;
	/** Largo mínimo de la cuerda. */
	public static final double MIN_ROPE = 3.0;
	/** Cuánto se acorta la cuerda por tick mientras subís por el arco (da el efecto de "recoger"). 0 = nada. */
	public static final double REEL_PER_TICK = 0.015;
	/** Impulso vertical al soltar la telaraña. */
	public static final double RELEASE_UP_BOOST = 0.20;
	/** Multiplicador horizontal al soltar. */
	public static final double RELEASE_FORWARD_BOOST = 1.06;

	private Vec anchor;
	private double ropeLength;

	public void attach(Vec anchorPoint, Vec bodyPos) {
		this.anchor = anchorPoint;
		this.ropeLength = Math.max(MIN_ROPE, anchorPoint.sub(bodyPos).length());
	}

	public Vec anchor() {
		return anchor;
	}

	/** Largo máximo de la cuerda al soltarla con la tecla de retroceso. */
	public static final double MAX_ROPE = 60.0;

	/** Acorta (valor negativo) o alarga (positivo) la cuerda. */
	public void reel(double delta) {
		ropeLength = Math.max(MIN_ROPE, Math.min(MAX_ROPE, ropeLength + delta));
	}

	public double ropeLength() {
		return ropeLength;
	}

	/**
	 * Deshace la física que Minecraft aplicó al final del tick anterior (solo válido en el aire),
	 * y devuelve la velocidad "real" que se usó para mover al jugador.
	 */
	public static Vec undoVanillaAirPhysics(Vec v) {
		return new Vec(
				v.x() / VANILLA_HORIZONTAL_DRAG,
				v.y() / VANILLA_VERTICAL_DRAG + VANILLA_GRAVITY,
				v.z() / VANILLA_HORIZONTAL_DRAG);
	}

	/**
	 * Un tick de columpio.
	 *
	 * @param bodyPos  posición del cuerpo del jugador (donde se ata la cuerda)
	 * @param trueVel  velocidad real, ya sin la física de Minecraft
	 * @return la velocidad que hay que dejarle al juego para el próximo tick
	 */
	public Vec swingStep(Vec bodyPos, Vec trueVel) {
		double vyBefore = trueVel.y();
		Vec v = new Vec(trueVel.x(), trueVel.y() - GRAVITY, trueVel.z()).scale(SWING_AIR_DRAG);

		// Mientras bajás en el arco, ganás velocidad hacia donde ya te movés.
		double h = v.horizontalLength();
		if (vyBefore < 0 && h > 0.05) {
			v = new Vec(v.x() + v.x() / h * PUMP, v.y(), v.z() + v.z() / h * PUMP);
		}

		// Recoger cuerda mientras subís: acelera el movimiento al pasar por el punto bajo.
		if (REEL_PER_TICK > 0 && v.y() > 0 && ropeLength > MIN_ROPE) {
			ropeLength = Math.max(MIN_ROPE, ropeLength - REEL_PER_TICK);
		}

		v = capSpeed(v);

		// Restricción de la cuerda: no podés alejarte más que su largo.
		Vec next = bodyPos.add(v);
		Vec rel = next.sub(anchor);
		double dist = rel.length();
		if (dist > ropeLength) {
			Vec constrained = anchor.add(rel.scale(ropeLength / dist));
			v = constrained.sub(bodyPos);
		}
		return v;
	}

	/** Un tick de inercia (después de soltar): casi sin fricción, con gravedad, sin cuerda. */
	public static Vec carryStep(Vec trueVel) {
		Vec v = new Vec(trueVel.x(), trueVel.y() - GRAVITY, trueVel.z());
		v = new Vec(v.x() * CARRY_AIR_DRAG, v.y() * 0.995, v.z() * CARRY_AIR_DRAG);
		return capSpeed(v);
	}

	/** Velocidad al soltar la telaraña: un saltito hacia arriba y un poco más rápido hacia adelante. */
	public static Vec releaseLaunch(Vec trueVel) {
		Vec v = new Vec(
				trueVel.x() * RELEASE_FORWARD_BOOST,
				trueVel.y() + RELEASE_UP_BOOST,
				trueVel.z() * RELEASE_FORWARD_BOOST);
		return capSpeed(v);
	}

	private static Vec capSpeed(Vec v) {
		double len = v.length();
		return len > MAX_SPEED ? v.scale(MAX_SPEED / len) : v;
	}
}
