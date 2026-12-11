package com.webswing.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Dibuja la telaraña como una cinta con textura entre tu mano y el punto de anclaje.
 *
 * La cinta siempre se orienta hacia la cámara, así se ve de frente desde cualquier ángulo.
 * La textura es textures/web/web_strand.png (16 x 64 píxeles, se repite a lo largo de la cuerda).
 */
public final class WebRopeRenderer {

	private static final Identifier TEXTURE =
			Identifier.fromNamespaceAndPath("webswing", "textures/web/web_strand.png");

	// ---- Ajustes de apariencia ----
	/** Mitad del ancho de la cinta, en bloques. */
	private static final float HALF_WIDTH = 0.07f;
	/** Cuántos bloques de largo cubre una repetición completa de la textura. */
	private static final double TEXTURE_LENGTH_BLOCKS = 2.0;
	/** Largo de cada tramo de cinta, en bloques. */
	private static final double SEGMENT_LENGTH = 2.0;
	/** Luz máxima: la telaraña no se oscurece de noche ni en cuevas. */
	private static final int FULL_BRIGHT = 0xF000F0;

	/** Punto de anclaje actual. null = no se dibuja nada. */
	private static volatile Vec anchor = null;
	/** true = sale de la mano derecha. */
	private static volatile boolean rightHand = true;
	/** true = ya te agarraste con las dos manos (manos arriba). */
	private static volatile boolean gripped = false;

	private WebRopeRenderer() {
	}

	public static void register() {
		LevelRenderEvents.AFTER_TRANSLUCENT_TERRAIN.register(WebRopeRenderer::render);
	}

	public static void show(Vec anchorPoint, boolean right, boolean twoHands) {
		anchor = anchorPoint;
		rightHand = right;
		gripped = twoHands;
	}

	public static void hide() {
		anchor = null;
	}

	private static void render(LevelRenderContext context) {
		Vec target = anchor;
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer player = mc.player;
		if (target == null || player == null) {
			return;
		}

		// Posición suave del jugador entre ticks, para que la cuerda no tiemble.
		float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		double px = Mth.lerp(partial, player.xo, player.getX());
		double py = Mth.lerp(partial, player.yo, player.getY());
		double pz = Mth.lerp(partial, player.zo, player.getZ());

		// La mano: a la altura del pecho, un poco a la derecha y adelante.
		double yaw = Math.toRadians(player.getYRot());
		double rightX = -Math.cos(yaw);
		double rightZ = -Math.sin(yaw);
		double fwdX = -Math.sin(yaw);
		double fwdZ = Math.cos(yaw);
		// Mano que lanza la telaraña: lado según dónde enganchaste; arriba si ya te agarraste.
		double side = rightHand ? 1.0 : -1.0;
		double lateral = gripped ? 0.22 : 0.38;
		double forward = gripped ? 0.12 : 0.35;
		double height = gripped ? 1.95 : 1.35;
		Vec hand = new Vec(
				px + rightX * lateral * side + fwdX * forward,
				py + height,
				pz + rightZ * lateral * side + fwdZ * forward);

		boolean firstPerson = FirstPersonArms.isFirstPerson();
		FirstPersonArms.View view = null;
		if (firstPerson) {
			view = FirstPersonArms.view(player, partial);
			if (gripped) {
				// Las dos manos se juntan y agarran la telaraña en el mismo punto.
				hand = FirstPersonArms.gripPoint(view, rightHand, target);
			} else {
				hand = FirstPersonArms.handTip(view, rightHand, target);
			}
		}

		Vec3 cam = context.levelState().cameraRenderState.pos;
		Vec camPos = new Vec(cam.x, cam.y, cam.z);

		PoseStack poseStack = context.poseStack();
		MultiBufferSource bufferSource = context.bufferSource();
		RenderType type = RenderTypes.entityTranslucent(TEXTURE);
		VertexConsumer consumer = bufferSource.getBuffer(type);

		poseStack.pushPose();
		poseStack.translate(-cam.x, -cam.y, -cam.z);
		PoseStack.Pose pose = poseStack.last();

		Vec full = target.sub(hand);
		double length = full.length();
		if (length > 0.2) {
			Vec dir = full.scale(1.0 / length);
			int segments = Math.max(1, (int) Math.ceil(length / SEGMENT_LENGTH));
			for (int i = 0; i < segments; i++) {
				double d0 = length * i / segments;
				double d1 = length * (i + 1) / segments;
				Vec p0 = hand.add(dir.scale(d0));
				Vec p1 = hand.add(dir.scale(d1));
				drawSegment(consumer, pose, p0, p1, dir, camPos, (float) (d0 / TEXTURE_LENGTH_BLOCKS),
						(float) (d1 / TEXTURE_LENGTH_BLOCKS));
			}
		}

		if (bufferSource instanceof MultiBufferSource.BufferSource batch) {
			batch.endBatch(type);
		}

		if (firstPerson) {
			RenderType skinType = RenderTypes.entityTranslucent(FirstPersonArms.skin(player));
			VertexConsumer arms = bufferSource.getBuffer(skinType);
			if (gripped) {
				FirstPersonArms.drawArm(arms, pose, view, rightHand, hand,
						FirstPersonArms.reachTo(view, rightHand, hand));
				FirstPersonArms.drawArm(arms, pose, view, !rightHand, hand,
						FirstPersonArms.reachTo(view, !rightHand, hand));
			} else {
				FirstPersonArms.drawArm(arms, pose, view, rightHand, target, FirstPersonArms.ARM_LENGTH);
			}
			if (bufferSource instanceof MultiBufferSource.BufferSource batch2) {
				batch2.endBatch(skinType);
			}
		}

		poseStack.popPose();
	}

	private static void drawSegment(VertexConsumer consumer, PoseStack.Pose pose, Vec p0, Vec p1, Vec dir,
			Vec camPos, float v0, float v1) {
		Vec mid = p0.add(p1).scale(0.5);
		Vec toCamera = camPos.sub(mid);
		Vec side = dir.cross(toCamera).normalized().scale(HALF_WIDTH);
		if (side.length() < 1.0E-6) {
			return;
		}
		Vec normal = side.cross(dir).normalized();

		Vec a = p0.sub(side);
		Vec b = p0.add(side);
		Vec c = p1.add(side);
		Vec d = p1.sub(side);

		vertex(consumer, pose, a, 0.0f, v0, normal);
		vertex(consumer, pose, b, 1.0f, v0, normal);
		vertex(consumer, pose, c, 1.0f, v1, normal);
		vertex(consumer, pose, d, 0.0f, v1, normal);
	}

	private static void vertex(VertexConsumer consumer, PoseStack.Pose pose, Vec p, float u, float v, Vec n) {
		consumer.addVertex(pose, (float) p.x(), (float) p.y(), (float) p.z())
				.setColor(255, 255, 255, 255)
				.setUv(u, v)
				.setOverlay(OverlayTexture.NO_OVERLAY)
				.setLight(FULL_BRIGHT)
				.setNormal(pose, (float) n.x(), (float) n.y(), (float) n.z());
	}
}
