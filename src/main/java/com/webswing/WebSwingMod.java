package com.webswing;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Parte común del mod (corre en el cliente y en el servidor). */
public class WebSwingMod implements ModInitializer {

	public static final String MOD_ID = "webswing";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		// Registrar el mensaje cliente -> servidor
		PayloadTypeRegistry.serverboundPlay().register(SwingStatePayload.TYPE, SwingStatePayload.CODEC);

		// Cuando el cliente avisa que se está columpiando, evitar el daño por caída.
		ServerPlayNetworking.registerGlobalReceiver(SwingStatePayload.TYPE, (payload, context) -> {
			if (payload.active()) {
				context.player().resetFallDistance();
			}
		});

		LOGGER.info("Web Swing cargado");
	}
}
