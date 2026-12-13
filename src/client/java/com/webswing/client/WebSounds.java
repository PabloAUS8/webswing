package com.webswing.client;

import com.webswing.WebSwingMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;

/**
 * Sonidos del mod (originales, generados para este proyecto). Se reproducen solo en tu cliente.
 * Los archivos están en assets/webswing/sounds y se declaran en assets/webswing/sounds.json.
 */
public final class WebSounds {
	private static final SoundEvent SHOOT = event("web_shoot");
	private static final SoundEvent STICK = event("web_stick");
	private static final SoundEvent RELEASE = event("web_release");
	private static final SoundEvent WIND = event("wind");
	private static final SoundEvent ZIP = event("web_zip");
	private static final SoundEvent TRICK = event("trick_whoosh");

	private static final java.util.Random RANDOM = new java.util.Random();

	private static int windCountdown = 0;
	private static double lastSpeed = 0;
	private static double lastSpeed2 = 0;
	/** Velocidades mínimas (bloques por tick) para que suene el viento en el balanceo y en vuelo libre. */
	private static final double SWING_PEAK_MIN_SPEED = 0.75;
	private static final double FREE_FLIGHT_MIN_SPEED = 1.1;

	private WebSounds() {
	}

	private static SoundEvent event(String name) {
		return SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath(WebSwingMod.MOD_ID, name));
	}

	private static void play(SoundEvent e, float volume, float pitch) {
		Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(e, pitch, volume));
	}

	public static void shoot() {
		play(SHOOT, 0.7f, 0.94f + RANDOM.nextFloat() * 0.16f);
	}

	public static void stick() {
		play(STICK, 0.55f, 0.95f + RANDOM.nextFloat() * 0.1f);
	}

	public static void release() {
		play(RELEASE, 0.4f, 0.95f + RANDOM.nextFloat() * 0.1f);
	}

	public static void zip() {
		play(ZIP, 0.7f, 1.0f);
	}

	public static void trick() {
		play(TRICK, 0.45f, 0.9f + RANDOM.nextFloat() * 0.2f);
	}

	/**
	 * Viento del balanceo: una "pasada" de whoosh cada vez que cruzás el punto más rápido del arco
	 * (donde la velocidad deja de subir y empieza a bajar), con más volumen y tono cuanto más rápido vas.
	 * Al volar libre o hacer zip suena una pasada más suave de vez en cuando. Despacio no suena nada.
	 */
	public static void windTick(double speed, boolean swinging) {
		double previous = lastSpeed;
		double beforePrevious = lastSpeed2;
		lastSpeed2 = lastSpeed;
		lastSpeed = speed;
		if (windCountdown > 0) {
			windCountdown--;
		}
		if (windCountdown > 0) {
			return;
		}
		if (swinging) {
			boolean peak = previous > speed && previous >= beforePrevious;
			if (peak && previous > SWING_PEAK_MIN_SPEED) {
				double sf = Math.min(1.0, (previous - SWING_PEAK_MIN_SPEED) / 1.0);
				play(WIND, (float) (0.30 + 0.55 * sf), (float) (0.90 + 0.25 * sf));
				windCountdown = 30;
			}
		} else if (speed > FREE_FLIGHT_MIN_SPEED) {
			double sf = Math.min(1.0, (speed - FREE_FLIGHT_MIN_SPEED) / 1.0);
			play(WIND, (float) (0.15 + 0.30 * sf), (float) (0.85 + 0.20 * sf));
			windCountdown = 40;
		}
	}

	public static void windStop() {
		windCountdown = 0;
		lastSpeed = 0;
		lastSpeed2 = 0;
	}
}
