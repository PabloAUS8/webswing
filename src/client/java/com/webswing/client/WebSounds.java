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
	private static final SoundEvent WIND = event("wind");
	private static final SoundEvent ZIP = event("web_zip");
	private static final SoundEvent TRICK = event("trick_whoosh");

	private static final java.util.Random RANDOM = new java.util.Random();

	private static int windCountdown = 0;
	/** Cada cuántos ticks arranca un trozo nuevo de viento (10 ticks = 0,5 s; cada trozo dura 1 s). */
	private static final int WIND_INTERVAL_TICKS = 10;
	/** Velocidad (bloques por tick) mínima para que suene, y volumen: base + extra cuanto más rápido. */
	private static final double WIND_MIN_SPEED = 0.35;
	private static final double WIND_BASE_VOLUME = 0.10;
	private static final double WIND_EXTRA_VOLUME = 0.38;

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

	public static void zip() {
		play(ZIP, 0.7f, 1.0f);
	}

	public static void trick() {
		play(TRICK, 0.45f, 0.9f + RANDOM.nextFloat() * 0.2f);
	}

	/**
	 * Viento constante: cada medio segundo arranca un trozo de 1 s con entrada y salida suaves, así que
	 * se solapan sin cortes. El volumen y el tono de cada trozo salen de tu velocidad en ese momento,
	 * y el viento sube y baja con ella. Muy despacio no suena.
	 */
	public static void windTick(double speed) {
		if (windCountdown > 0) {
			windCountdown--;
			return;
		}
		if (speed < WIND_MIN_SPEED) {
			return;
		}
		windCountdown = WIND_INTERVAL_TICKS - 1;
		double sf = Math.min(1.0, (speed - WIND_MIN_SPEED) / 1.5);
		float volume = (float) (WIND_BASE_VOLUME + WIND_EXTRA_VOLUME * sf * sf);
		float pitch = (float) (0.90 + 0.22 * sf);
		play(WIND, volume, pitch);
	}

	public static void windStop() {
		windCountdown = 0;
	}
}
