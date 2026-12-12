package com.webswing.client;

import com.webswing.WebSwingMod;
import com.zigythebird.playeranim.animation.PlayerAnimationController;
import com.zigythebird.playeranim.api.PlayerAnimationAccess;
import com.zigythebird.playeranim.api.PlayerAnimationFactory;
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

	public enum Pose { NONE, THROW_RIGHT, THROW_LEFT, HANG, HANG_RISE, HANG_DIVE, HANG_FAST, LAUNCH, CARRY_RISE, CARRY_TUCK, CARRY_SPREAD, CARRY }

	private static Pose current = Pose.NONE;

	private SwingAnimator() {
	}

	public static void register() {
		PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(LAYER, 1500,
				player -> new PlayerAnimationController(player,
						(controller, state, animSetter) -> PlayState.STOP));
	}

	public static void reset() {
		current = Pose.NONE;
	}

	/** Cambia la pose solo cuando cambia (no se llama cada tick a la librería). */
	public static void set(LocalPlayer player, Pose pose) {
		if (pose == current) {
			return;
		}
		current = pose;
		PlayerAnimationController controller =
				(PlayerAnimationController) PlayerAnimationAccess.getPlayerAnimationLayer(player, LAYER);
		if (controller == null) {
			return;
		}
		switch (pose) {
			case THROW_RIGHT -> controller.triggerAnimation(THROW_RIGHT);
			case THROW_LEFT -> controller.triggerAnimation(THROW_LEFT);
			case LAUNCH -> controller.triggerAnimation(LAUNCH);
			case HANG_FAST -> controller.triggerAnimation(HANG_FAST);
			case CARRY_TUCK -> controller.triggerAnimation(CARRY_TUCK);
			case CARRY_SPREAD -> controller.triggerAnimation(CARRY_SPREAD);
			case HANG_RISE -> controller.triggerAnimation(HANG_RISE);
			case HANG_DIVE -> controller.triggerAnimation(HANG_DIVE);
			case CARRY_RISE -> controller.triggerAnimation(CARRY_RISE);
			case HANG -> controller.triggerAnimation(HANG);
			case CARRY -> controller.triggerAnimation(CARRY);
			case NONE -> controller.stopTriggeredAnimation();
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
