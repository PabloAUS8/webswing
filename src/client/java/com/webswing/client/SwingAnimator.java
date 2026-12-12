package com.webswing.client;

import com.webswing.WebSwingMod;
import com.zigythebird.playeranim.animation.PlayerAnimationController;
import com.zigythebird.playeranim.api.PlayerAnimationAccess;
import com.zigythebird.playeranim.api.PlayerAnimationFactory;
import com.zigythebird.playeranimcore.animation.layered.modifier.AbstractFadeModifier;
import com.zigythebird.playeranimcore.easing.EasingType;
import com.zigythebird.playeranimcore.enums.PlayState;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.Identifier;

/**
 * Pone las poses del jugador (colgado, en vuelo) usando Player Animation Library.
 * Todo lo de la librería está aislado en este archivo.
 */
public final class SwingAnimator {
	private static final Identifier LAYER =
			Identifier.fromNamespaceAndPath(WebSwingMod.MOD_ID, "swing_layer");
	private static final Identifier HANG =
			Identifier.fromNamespaceAndPath(WebSwingMod.MOD_ID, "swing_hang");
	private static final Identifier THROW_RIGHT =
			Identifier.fromNamespaceAndPath(WebSwingMod.MOD_ID, "swing_throw_right");
	private static final Identifier THROW_LEFT =
			Identifier.fromNamespaceAndPath(WebSwingMod.MOD_ID, "swing_throw_left");
	private static final Identifier LAUNCH =
			Identifier.fromNamespaceAndPath(WebSwingMod.MOD_ID, "swing_launch");
	private static final Identifier HANG_RISE =
			Identifier.fromNamespaceAndPath(WebSwingMod.MOD_ID, "swing_hang_rise");
	private static final Identifier HANG_DIVE =
			Identifier.fromNamespaceAndPath(WebSwingMod.MOD_ID, "swing_hang_dive");
	private static final Identifier HANG_FAST =
			Identifier.fromNamespaceAndPath(WebSwingMod.MOD_ID, "swing_hang_fast");
	private static final Identifier CARRY_TUCK =
			Identifier.fromNamespaceAndPath(WebSwingMod.MOD_ID, "swing_carry_tuck");
	private static final Identifier CARRY_SPREAD =
			Identifier.fromNamespaceAndPath(WebSwingMod.MOD_ID, "swing_carry_spread");
	private static final Identifier CARRY_RISE =
			Identifier.fromNamespaceAndPath(WebSwingMod.MOD_ID, "swing_carry_rise");
	private static final Identifier CARRY =
			Identifier.fromNamespaceAndPath(WebSwingMod.MOD_ID, "swing_carry");

	public enum Pose { NONE, THROW_RIGHT, THROW_LEFT, HANG, HANG_RISE, HANG_DIVE, HANG_FAST, LAUNCH, CARRY_RISE, CARRY_TUCK, CARRY_SPREAD, CARRY, TRICK_FRONT, TRICK_BACK, TRICK_ROLL_LEFT, TRICK_ROLL_RIGHT, TRICK_SPIN }

	private static Pose current = Pose.NONE;

	public static Pose currentPose() {
		return current;
	}

	/**
	 * Donde queda la mano (o el punto donde se juntan las dos) respecto a tus pies, segun la pose:
	 * {lateral derecha, adelante, arriba}, en bloques, en el sentido en que mira el cuerpo.
	 * Valores: inclinacion del cuerpo, giro x del brazo, giro z del brazo (convencion del brazo derecho).
	 */
	public static double[] handOffsets(Pose pose, boolean webOnRight) {
		double lean;
		double armX;
		double armZ;
		boolean twoHands = true;
		switch (pose) {
			case THROW_RIGHT, THROW_LEFT -> {
				lean = 10; armX = -155; armZ = 6; twoHands = false;
			}
			case HANG -> {
				lean = 14; armX = -165; armZ = 24;
			}
			case HANG_RISE -> {
				lean = 4; armX = -168; armZ = 24;
			}
			case HANG_DIVE -> {
				lean = 30; armX = -160; armZ = 26;
			}
			case HANG_FAST -> {
				lean = 46; armX = -158; armZ = 26;
			}
			default -> {
				return null;
			}
		}
		double b = Math.toRadians(lean);
		double th = Math.toRadians(armX);
		double ph = Math.toRadians(armZ);
		double len = 0.675;
		double shoulderUp = 0.7 + 0.65 * Math.cos(b);
		double shoulderFwd = 0.65 * Math.sin(b);
		double upVec = -Math.cos(th);
		double fwdVec = -Math.sin(th);
		double outward = -upVec * Math.sin(ph);
		double up = shoulderUp + len * upVec * Math.cos(ph);
		double fwd = shoulderFwd + len * fwdVec;
		double lateral = 0.0;
		if (!twoHands) {
			lateral = (webOnRight ? 1.0 : -1.0) * (0.28 + len * outward);
		}
		return new double[] {lateral, fwd, up};
	}

	private SwingAnimator() {
	}

	public static void register() {
		PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(LAYER, 1500,
				player -> new PlayerAnimationController(player,
						(controller, state, animSetter) -> PlayState.STOP));
	}

	public static void reset() {
		current = Pose.NONE;
		currentBank = 0;
	}

	/** Cambia la pose solo cuando cambia (no se llama cada tick a la librería). */
	/** Cuántos ticks dura el fundido entre una animación y la siguiente. */
	private static final int FADE_TICKS = 6;
	private static int currentBank = 0;

	private static Identifier idFor(Pose pose, int bank) {
		String base = switch (pose) {
			case THROW_RIGHT -> "swing_throw_right";
			case THROW_LEFT -> "swing_throw_left";
			case LAUNCH -> "swing_launch";
			case HANG -> "swing_hang";
			case HANG_RISE -> "swing_hang_rise";
			case HANG_DIVE -> "swing_hang_dive";
			case HANG_FAST -> "swing_hang_fast";
			case CARRY_TUCK -> "swing_carry_tuck";
			case CARRY_SPREAD -> "swing_carry_spread";
			case CARRY_RISE -> "swing_carry_rise";
			case CARRY -> "swing_carry";
			case TRICK_FRONT -> "trick_front_flip";
			case TRICK_BACK -> "trick_back_flip";
			case TRICK_ROLL_LEFT -> "trick_roll_left";
			case TRICK_ROLL_RIGHT -> "trick_roll_right";
			case TRICK_SPIN -> "trick_spin";
			case NONE -> null;
		};
		if (base == null) {
			return null;
		}
		boolean banks = pose == Pose.HANG || pose == Pose.HANG_RISE || pose == Pose.HANG_DIVE
				|| pose == Pose.HANG_FAST;
		if (banks && bank != 0) {
			base = base + (bank > 0 ? "_r" : "_l");
		}
		return Identifier.fromNamespaceAndPath(WebSwingMod.MOD_ID, base);
	}

	/**
	 * bank: -1 = pies hacia la izquierda, 0 = recto, +1 = pies hacia la derecha.
	 * Cada cambio de animación se hace con un fundido corto para que no haya saltos.
	 */
	public static void set(LocalPlayer player, Pose pose, int bank) {
		if (pose == current && bank == currentBank) {
			return;
		}
		boolean wasPlaying = current != Pose.NONE;
		current = pose;
		currentBank = bank;
		PlayerAnimationController controller =
				(PlayerAnimationController) PlayerAnimationAccess.getPlayerAnimationLayer(player, LAYER);
		if (controller == null) {
			return;
		}
		Identifier id = idFor(pose, bank);
		if (id == null) {
			controller.stopTriggeredAnimation();
		} else if (wasPlaying) {
			int fade = pose.name().startsWith("TRICK") ? 3 : FADE_TICKS;
			controller.replaceAnimationWithFade(
					AbstractFadeModifier.standardFadeIn(fade, EasingType.EASE_IN_OUT_SINE), id);
		} else {
			controller.triggerAnimation(id);
		}
	}

	/** Para pruebas: reproduce una animación por nombre. Devuelve el texto del resultado. */
	public static String playRaw(LocalPlayer player, String name) {
		current = Pose.NONE;
		PlayerAnimationController controller =
				(PlayerAnimationController) PlayerAnimationAccess.getPlayerAnimationLayer(player, LAYER);
		if (controller == null) {
			return "controlador = null (la capa no se registro)";
		}
		boolean ok = controller.triggerAnimation(Identifier.fromNamespaceAndPath(WebSwingMod.MOD_ID, name));
		return ok ? "ok" : "FALLO: no encuentra la animacion";
	}

	public static void stopRaw(LocalPlayer player) {
		PlayerAnimationController controller =
				(PlayerAnimationController) PlayerAnimationAccess.getPlayerAnimationLayer(player, LAYER);
		if (controller != null) {
			controller.stopTriggeredAnimation();
		}
	}
}
