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
 * Dibuja la telaraña: dos hilos finos y brillantes trenzados entre tu mano y el anclaje,
 * más una salpicadura de telaraña en la pared donde se pegó.
 * Texturas originales: textures/web/web_line.png y textures/web/web_splat.png.
 */
public final class WebRopeRenderer {

	private static final Identifier LINE_TEXTURE =
			Identifier.fromNamespaceAndPath("webswing", "textures/web/web_line.png");
	private static final Identifier SPLAT_TEXTURE =
			Identifier.fromNamespaceAndPath("webswing", "textures/web/web_splat.png");

	// ---- Ajustes de apariencia ----
	/** Mitad del ancho de cada hilo, en bloques. */
	private static final double STRAND_HALF_WIDTH = 0.014;
	/** Cuánto se separan los dos hilos al trenzarse, en bloques. */
	private static final double BRAID_AMPLITUDE = 0.03;
	/** Largo de una vuelta completa de trenzado, en bloques. */
	private static final double BRAID_PERIOD = 1.6;
	/** Distancia entre puntos del hilo, en bloques. */
	private static final double STEP = 0.4;
	/** Tamaño de la salpicadura en la pared (lado del cuadrado), en bloques. */
	private static final double SPLAT_SIZE = 1.1;
	private static final int FULL_BRIGHT = 0xF000F0;

	private static volatile Vec anchor = null;
	/** true = sale de la mano derecha. */
	private static volatile boolean rightHand = true;
	/** true = ya te agarraste con las dos manos. */
	private static volatile boolean gripped = false;
	/** true = zip con las dos manos: dos telarañas hacia el mismo punto. */
	private static volatile boolean zip = false;

	private WebRopeRenderer() {
	}

	public static void register() {
		LevelRenderEvents.AFTER_TRANSLUCENT_TERRAIN.register(WebRopeRenderer::render);
	}

	public static void show(Vec anchorPoint, boolean right, boolean twoHands) {
		anchor = anchorPoint;
		rightHand = right;
		gripped = twoHands;
		zip = false;
	}

	public static void showZip(Vec target) {
		anchor = target;
		zip = true;
		gripped = true;
	}

	public static void hide() {
		anchor = null;
		zip = false;
	}

	private static void render(LevelRenderContext context) {
		Vec target = anchor;
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer player = mc.player;
		if (target == null || player == null) {
			return;
		}

		float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		double px = Mth.lerp(partial, player.xo, player.getX());
		double py = Mth.lerp(partial, player.yo, player.getY());
		double pz = Mth.lerp(partial, player.zo, player.getZ());

		// Mano en tercera persona: sale de donde realmente quedan las manos con la pose en tiempo real.
		double bodyYawDeg = Mth.rotLerp(partial, player.yBodyRotO, player.yBodyRot);
		Vec hand = SwingProcedural.handWorld(new Vec(px, py, pz), bodyYawDeg, rightHand);
		Vec hand2 = null;
		if (zip) {
			hand = SwingProcedural.handWorldSingle(new Vec(px, py, pz), bodyYawDeg, true);
			hand2 = SwingProcedural.handWorldSingle(new Vec(px, py, pz), bodyYawDeg, false);
		}

		boolean firstPerson = FirstPersonArms.isFirstPerson();
		FirstPersonArms.View view = null;
		if (firstPerson) {
			view = FirstPersonArms.view(player, partial);
			if (zip) {
				Vec aim = FirstPersonArms.aimPoint(view, target);
				hand = FirstPersonArms.handTip(view, true, aim);
				hand2 = FirstPersonArms.handTip(view, false, aim);
			} else {
				hand = gripped
						? FirstPersonArms.gripPoint(view, rightHand, target)
						: FirstPersonArms.handTip(view, rightHand, FirstPersonArms.aimPoint(view, target));
			}
		}

		Vec3 cam = context.levelState().cameraRenderState.pos;
		Vec camPos = new Vec(cam.x, cam.y, cam.z);

		PoseStack poseStack = context.poseStack();
		MultiBufferSource bufferSource = context.bufferSource();

		poseStack.pushPose();
		poseStack.translate(-cam.x, -cam.y, -cam.z);
		PoseStack.Pose pose = poseStack.last();

		// --- Hilos ---
		RenderType lineType = RenderTypes.entityTranslucent(LINE_TEXTURE);
		VertexConsumer lines = bufferSource.getBuffer(lineType);
		drawBraid(lines, pose, hand, target, camPos);
		if (hand2 != null) {
			drawBraid(lines, pose, hand2, target, camPos);
		}
		flush(bufferSource, lineType);

		// --- Salpicadura en la pared ---
		RenderType splatType = RenderTypes.entityTranslucent(SPLAT_TEXTURE);
		VertexConsumer splat = bufferSource.getBuffer(splatType);
		drawSplat(splat, pose, target, camPos);
		flush(bufferSource, splatType);

		// --- Brazos en primera persona ---
		if (firstPerson) {
			RenderType skinType = RenderTypes.entityTranslucent(FirstPersonArms.skin(player));
			VertexConsumer arms = bufferSource.getBuffer(skinType);
			if (zip) {
				Vec aim = FirstPersonArms.aimPoint(view, target);
				FirstPersonArms.drawArm(arms, pose, view, true, aim, FirstPersonArms.ARM_LENGTH);
				FirstPersonArms.drawArm(arms, pose, view, false, aim, FirstPersonArms.ARM_LENGTH);
			} else if (gripped) {
				FirstPersonArms.drawArm(arms, pose, view, rightHand, hand,
						FirstPersonArms.reachTo(view, rightHand, hand));
				FirstPersonArms.drawArm(arms, pose, view, !rightHand, hand,
						FirstPersonArms.reachTo(view, !rightHand, hand));
			} else {
				FirstPersonArms.drawArm(arms, pose, view, rightHand, FirstPersonArms.aimPoint(view, target),
						FirstPersonArms.ARM_LENGTH);
			}
			flush(bufferSource, skinType);
		}

		poseStack.popPose();
	}

	private static void flush(MultiBufferSource source, RenderType type) {
		if (source instanceof MultiBufferSource.BufferSource batch) {
			batch.endBatch(type);
		}
	}

	/** Dos hilos finos que se cruzan como una trenza entre la mano y el anclaje. */
	private static void drawBraid(VertexConsumer consumer, PoseStack.Pose pose, Vec hand, Vec target, Vec camPos) {
		Vec full = target.sub(hand);
		double length = full.length();
		if (length < 0.2) {
			return;
		}
		Vec dir = full.scale(1.0 / length);
		Vec toCamera = camPos.sub(hand);
		// "Lado": perpendicular a la cuerda y a la cámara, para que la trenza se vea de frente.
		Vec side = dir.cross(toCamera).normalized();
		if (side.length() < 1.0E-6) {
			return;
		}

		int steps = Math.max(2, (int) Math.ceil(length / STEP));
		for (int strand = 0; strand < 2; strand++) {
			double phase = strand * Math.PI;
			Vec prev = null;
			double prevD = 0;
			for (int i = 0; i <= steps; i++) {
				double d = length * i / steps;
				// Los hilos se pegan al principio y al final (amplitud 0 en los extremos).
				double taper = Math.sin(Math.PI * Math.min(1.0, d / length));
				double offset = Math.sin(d / BRAID_PERIOD * 2 * Math.PI + phase) * BRAID_AMPLITUDE * taper;
				Vec p = hand.add(dir.scale(d)).add(side.scale(offset));
				if (prev != null) {
					ribbonSegment(consumer, pose, prev, p, camPos);
				}
				prev = p;
				prevD = d;
			}
		}
	}

	private static void ribbonSegment(VertexConsumer consumer, PoseStack.Pose pose, Vec p0, Vec p1, Vec camPos) {
		Vec dir = p1.sub(p0);
		if (dir.length() < 1.0E-6) {
			return;
		}
		Vec mid = p0.add(p1).scale(0.5);
		Vec s = dir.cross(camPos.sub(mid)).normalized().scale(STRAND_HALF_WIDTH);
		if (s.length() < 1.0E-9) {
			return;
		}
		Vec n = s.cross(dir).normalized();
		vertex(consumer, pose, p0.sub(s), 0f, 0f, n);
		vertex(consumer, pose, p0.add(s), 1f, 0f, n);
		vertex(consumer, pose, p1.add(s), 1f, 1f, n);
		vertex(consumer, pose, p1.sub(s), 0f, 1f, n);
	}

	/** Cuadrado con la salpicadura pegado a la cara del bloque más cercana a ti. */
	private static void drawSplat(VertexConsumer consumer, PoseStack.Pose pose, Vec target, Vec camPos) {
		Vec toCam = camPos.sub(target);
		double ax = Math.abs(toCam.x()), ay = Math.abs(toCam.y()), az = Math.abs(toCam.z());
		Vec normal;
		Vec u;
		Vec v;
		double half = SPLAT_SIZE / 2.0;
		if (ax >= ay && ax >= az) {
			normal = new Vec(Math.signum(toCam.x()), 0, 0);
			u = new Vec(0, 0, half);
			v = new Vec(0, half, 0);
		} else if (ay >= az) {
			normal = new Vec(0, Math.signum(toCam.y()), 0);
			u = new Vec(half, 0, 0);
			v = new Vec(0, 0, half);
		} else {
			normal = new Vec(0, 0, Math.signum(toCam.z()));
			u = new Vec(half, 0, 0);
			v = new Vec(0, half, 0);
		}
		Vec c = target.add(normal.scale(0.02));
		Vec a = c.sub(u).sub(v);
		Vec b = c.add(u).sub(v);
		Vec d = c.add(u).add(v);
		Vec e = c.sub(u).add(v);
		// Se emite en las dos orientaciones para que sea visible sea cual sea el sentido de la cara.
		vertex(consumer, pose, a, 0f, 1f, normal);
		vertex(consumer, pose, b, 1f, 1f, normal);
		vertex(consumer, pose, d, 1f, 0f, normal);
		vertex(consumer, pose, e, 0f, 0f, normal);
		vertex(consumer, pose, e, 0f, 0f, normal);
		vertex(consumer, pose, d, 1f, 0f, normal);
		vertex(consumer, pose, b, 1f, 1f, normal);
		vertex(consumer, pose, a, 0f, 1f, normal);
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
