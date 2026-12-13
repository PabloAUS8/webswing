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

	/** Cada cuántos ticks se lanza un trozo de viento (cada trozo dura 0,9 s y se funde con el siguiente). */
	private static final int WIND_INTERVAL_TICKS = 12;
	private static int windCountdown = 0;
	/** Velocidad (bloques por tick) a partir de la cual empieza a sonar el viento. */
	private static final double WIND_MIN_SPEED = 1.0;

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
	 * Viento: suena más fuerte y más agudo cuanto más rápido vas. Se llama una vez por tick con
	 * tu velocidad (bloques por tick); por debajo de cierta velocidad no suena.
	 */
	public static void windTick(double speed) {
		// Solo suena cuando vas realmente rápido; despacio no suena nada.
		if (speed < WIND_MIN_SPEED) {
			windCountdown = 0;
			return;
		}
		if (windCountdown > 0) {
			windCountdown--;
			return;
		}
		windCountdown = WIND_INTERVAL_TICKS;
		double sf = Math.min(1.0, (speed - WIND_MIN_SPEED) / 1.0);
		float volume = (float) (0.06 + 0.26 * sf);
		float pitch = (float) (0.85 + 0.30 * sf);
		play(WIND, volume, pitch);
	}

	public static void windStop() {
		windCountdown = 0;
	}
}
