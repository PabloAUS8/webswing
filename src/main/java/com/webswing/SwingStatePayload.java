package com.webswing;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * Mensaje del cliente al servidor: "estoy columpiándome".
 *
 * El jugador se mueve desde el cliente, pero el daño por caída lo calcula el servidor.
 * Mientras llegue este mensaje, el servidor pone en cero la distancia de caída del
 * jugador, así no te lastimás al columpiarte.
 */
public record SwingStatePayload(boolean active) implements CustomPacketPayload {

	public static final Identifier ID = Identifier.fromNamespaceAndPath(WebSwingMod.MOD_ID, "swing_state");

	public static final CustomPacketPayload.Type<SwingStatePayload> TYPE = new CustomPacketPayload.Type<>(ID);

	public static final StreamCodec<RegistryFriendlyByteBuf, SwingStatePayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.BOOL, SwingStatePayload::active,
			SwingStatePayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
