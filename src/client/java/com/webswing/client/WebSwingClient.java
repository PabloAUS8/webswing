package com.webswing.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.webswing.SwingStatePayload;
import com.webswing.WebSwingMod;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Lado del cliente: lee la tecla, busca dónde engancharse y mueve al jugador.
 *
 * Estados:
 *  NONE  - caminando normal.
 *  SWING - colgado de la telaraña (mientras mantenés la tecla).
 *  CARRY - después de soltar: conservás el impulso un rato (y podés volver a lanzar otra telaraña).
 */
public class WebSwingClient implements ClientModInitializer {

	// ---- Ajustes ----
	/** Alcance máximo de la telaraña, en bloques. */
	private static final double MAX_RANGE = 45.0;
	/** Distancia mínima al punto de anclaje. */
	private static final double MIN_ANCHOR_DISTANCE = 5.0;
	/** El punto de anclaje tiene que estar al menos esto por encima de tus ojos. */
	private static final double MIN_ANCHOR_HEIGHT = 3.0;
	/** Ángulos (en grados hacia arriba) que prueba para encontrar dónde engancharse, en orden de preferencia. */
	private static final double[] ANCHOR_ANGLES = { 45, 55, 35, 65, 28, 75 };
	/** Altura del cuerpo donde se ata la cuerda (desde los pies). */
	private static final double BODY_OFFSET = 1.0;
	/** Cuántos ticks dura la física de inercia después de soltar (20 ticks = 1 segundo). */
	private static final int CARRY_PHYSICS_TICKS = 40;
	/** Máximo de ticks en estado de inercia antes de volver al estado normal. */
	private static final int CARRY_MAX_TICKS = 120;

	/** Tirón inicial hacia el punto de anclaje al lanzar la telaraña (bloques por tick). */
	private static final double ATTACH_PULL = 0.55;
	/** Salto extra si lanzás la telaraña estando en el suelo. */
	private static final double LAUNCH_FROM_GROUND = 0.45;

	/** Cuánto se recoge la cuerda por tick al mantener W (bloques). */
	private static final double REEL_IN = 0.25;
	/** Cuánto se suelta la cuerda por tick al mantener S (bloques). */
	private static final double REEL_OUT = 0.20;
	/** Empuje lateral por tick con A y D (bloques por tick). */
	private static final double STEER_ACCEL = 0.018;

	/** Ventana (en ticks) para que dos toques de espacio cuenten como doble toque. 20 ticks = 1 segundo. */
	private static final int DOUBLE_TAP_TICKS = 8;
	/** Espera entre impulsos en el aire. */
	private static final int BOOST_COOLDOWN_TICKS = 25;
	/** Impulso hacia adelante del doble espacio en el aire (bloques por tick). */
	private static final double AIR_BOOST_FORWARD = 0.55;
	/** Impulso hacia arriba que acompaña al del aire. */
	private static final double AIR_BOOST_UP = 0.12;
	/** Salto con espacio al tocar el suelo mientras te columpiás. */
	private static final double GROUND_PUSH_UP = 0.65;
	/** Salto con doble espacio al tocar el suelo (más fuerte). */
	private static final double GROUND_PUSH_UP_DOUBLE = 0.95;
	/** Tirón hacia el ancla que acompaña al salto desde el suelo. */
	private static final double GROUND_PUSH_PULL = 0.25;

	private enum Mode { NONE, SWING, CARRY, ZIP }

	private static KeyMapping swingKey;
	private static KeyMapping calibrateKey;
	private static KeyMapping trickKey;
	private static KeyMapping zipKey;
	// ---- Zip con las dos manos ----
	private static final double ZIP_RANGE = 60.0;
	private static final double ZIP_MIN_DISTANCE = 6.0;
	private static final double ZIP_ARRIVE_DISTANCE = 3.0;
	private static final double ZIP_MAX_SPEED = 1.9;
	private static final int ZIP_MAX_TICKS = 90;
	private Vec zipTarget = null;
	// ---- Ayuda para no rozar el suelo ----
	private static final double GROUND_ASSIST_DIST = 2.4;
	private static final double GROUND_ASSIST_REEL = 0.22;
	/** Ticks que dura una acrobacia y cuál se está haciendo. */
	private static final int TRICK_TICKS = 14;
	private int trickTicks = 0;
	private SwingAnimator.Pose trickPose = SwingAnimator.Pose.NONE;
	private int calibrationStep = 0;
	private static final String[] CAL_NAMES = {
			"cal_1: brazo DERECHO, x = -90",
			"cal_2: brazo DERECHO, x = +90",
			"cal_3: brazo DERECHO, z = +90",
			"cal_4: brazo DERECHO, z = -90",
			"cal_5: CUERPO (torso), x = +45",
			"cal_6: pierna DERECHA, x = +60",
			"cal_7: CABEZA, x = -45"
	};

	private final SwingPhysics physics = new SwingPhysics();
	private Mode mode = Mode.NONE;
	private BlockPos anchorBlock = BlockPos.ZERO;
	private int ticksInMode = 0;
	/** true si la telaraña se lanzó con la mano derecha. */
	private boolean webOnRight = true;
	/** ticks restantes de la animación de impulso al soltar. */
	private int launchTicks = 0;
	/** true mientras ocultamos la mano vacía de Minecraft (la ponemos invisible solo en el cliente). */
	private boolean handHidden = false;
	/** Fase del balanceo para la animación: true = subiendo (histéresis para no parpadear). */
	private boolean risingPhase = false;
	/** Ticks hasta que suena el golpe de la telaraña al pegarse (0 = nada pendiente). */
	private int stickSoundCountdown = 0;
	private boolean fastPhase = false;
	private boolean wasInvisible = false;
	private static final int THROW_TICKS = 8;
	/** Velocidad lateral (bloques/tick) a partir de la cual se inclina el cuerpo, y a la que vuelve recto. */
	private static final double BANK_ENTER = 0.14;
	private static final double BANK_EXIT = 0.06;
	private static final int LAUNCH_ANIM_TICKS = 9;
	private int groundTicks = 0;
	private boolean leftGround = false;
	private int cooldown = 0;

	// Detección de toques de espacio
	private boolean jumpWasDown = false;
	private int tickCounter = 0;
	private int lastJumpPressTick = -1000;
	private int boostCooldown = 0;

	@Override
	public void onInitializeClient() {
		KeyMapping.Category category = KeyMapping.Category.register(
				Identifier.fromNamespaceAndPath(WebSwingMod.MOD_ID, "main"));

		swingKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.webswing.swing",
				InputConstants.Type.KEYSYM,
				InputConstants.KEY_R,
				category));

		trickKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.webswing.trick",
				InputConstants.Type.KEYSYM,
				InputConstants.KEY_V,
				category));

		zipKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.webswing.zip",
				InputConstants.Type.KEYSYM,
				InputConstants.KEY_X,
				category));

		calibrateKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.webswing.calibrate",
				InputConstants.Type.KEYSYM,
				InputConstants.KEY_K,
				category));

		ClientTickEvents.END_CLIENT_TICK.register(this::onTick);
		WebRopeRenderer.register();
		SwingAnimator.register();
		SwingProcedural.register();
	}

	private void onTick(Minecraft client) {
		LocalPlayer player = client.player;
		if (player == null || client.level == null) {
			mode = Mode.NONE;
			WebRopeRenderer.hide();
			SwingAnimator.reset();
			handHidden = false;
			return;
		}

		while (calibrateKey.consumeClick()) {
			if (calibrationStep < CAL_NAMES.length) {
				String result = SwingAnimator.playRaw(player, "cal_" + (calibrationStep + 1));
				player.sendSystemMessage(
						net.minecraft.network.chat.Component.literal(CAL_NAMES[calibrationStep] + " -> " + result));
				calibrationStep++;
			} else {
				SwingAnimator.stopRaw(player);
				player.sendSystemMessage(net.minecraft.network.chat.Component.literal("calibracion terminada"));
				calibrationStep = 0;
			}
		}

		// Acrobacia manual: V en el aire después de soltar. Las teclas de movimiento eligen cuál.
		while (trickKey.consumeClick()) {
			if (mode == Mode.CARRY && !SwingProcedural.isTricking() && ticksInMode >= 2 && !player.onGround()) {
				boolean fwd = client.options.keyUp.isDown();
				boolean back = client.options.keyDown.isDown();
				boolean left = client.options.keyLeft.isDown();
				boolean right = client.options.keyRight.isDown();
				SwingProcedural.Trick pick;
				if (left && !right) {
					pick = SwingProcedural.Trick.ROLL_LEFT;
				} else if (right && !left) {
					pick = SwingProcedural.Trick.ROLL_RIGHT;
				} else if (back && !fwd) {
					pick = SwingProcedural.Trick.BACK_FLIP;
				} else if (fwd) {
					pick = SwingProcedural.Trick.FRONT_FLIP;
				} else {
					pick = SwingProcedural.Trick.SPIN;
				}
				startTrickWithSound(pick);
			}
		}

		// Zip: tirarte rápido con las dos manos hacia el bloque al que mirás.
		while (zipKey.consumeClick()) {
			if (mode != Mode.ZIP && cooldown == 0 && !player.isInWater() && !player.isInLava()
					&& !player.isPassenger() && !player.isSpectator()) {
				tryZip(client, player);
			}
		}

		tickCounter++;
		if (cooldown > 0) {
			cooldown--;
		}
		if (boostCooldown > 0) {
			boostCooldown--;
		}

		// Detectar el momento exacto en que se aprieta espacio (no mientras se mantiene).
		boolean jumpDown = client.screen == null && client.options.keyJump.isDown();
		boolean jumpPressed = jumpDown && !jumpWasDown;
		jumpWasDown = jumpDown;

		boolean wantsSwing = client.screen == null && swingKey.isDown();
		boolean blocked = player.isInWater() || player.isInLava() || player.isPassenger()
				|| player.isFallFlying() || player.isSpectator();

		switch (mode) {
			case NONE -> {
				if (wantsSwing && cooldown == 0 && !blocked) {
					tryAttach(client, player);
				}
			}
			case SWING -> tickSwing(client, player, wantsSwing, blocked, jumpPressed);
			case CARRY -> tickCarry(client, player, wantsSwing, blocked);
			case ZIP -> tickZip(client, player, blocked);
		}

		// La telaraña solo se dibuja mientras estás colgado.
		if (mode != Mode.SWING && mode != Mode.ZIP) {
			WebRopeRenderer.hide();
		}

		if (launchTicks > 0) {
			launchTicks--;
		}
		updateHandHidden(player);
		double vy = player.getDeltaMovement().y;
		double speedH = player.getDeltaMovement().horizontalDistance();
		if (speedH > 0.95) {
			fastPhase = true;
		} else if (speedH < 0.8) {
			fastPhase = false;
		}
		if (vy > 0.06) {
			risingPhase = true;
		} else if (vy < -0.06) {
			risingPhase = false;
		}
		// Sonidos: golpe de la telaraña al pegarse y viento según la velocidad.
		if (stickSoundCountdown > 0 && --stickSoundCountdown == 0 && (mode == Mode.SWING || mode == Mode.ZIP)) {
			WebSounds.stick();
		}
		if (mode == Mode.NONE) {
			WebSounds.windStop();
		} else {
			WebSounds.windTick(player.getDeltaMovement().length(), mode == Mode.SWING);
		}

		// Las poses fijas ya no se usan: el cuerpo se calcula en tiempo real (SwingProcedural).
		SwingAnimator.set(player, SwingAnimator.Pose.NONE, 0);
		SwingProcedural.Kind procKind = mode == Mode.SWING ? SwingProcedural.Kind.SWING
				: (mode == Mode.CARRY ? SwingProcedural.Kind.CARRY
						: (mode == Mode.ZIP ? SwingProcedural.Kind.ZIP : SwingProcedural.Kind.NONE));
		Vec feetPos = toVec(player.position());
		SwingProcedural.tick(procKind, feetPos, player.yBodyRot, toVec(player.getDeltaMovement()),
				mode == Mode.SWING ? physics.anchor() : feetPos, webOnRight, ticksInMode, launchTicks);
	}

	// ------------------------------------------------------------------
	// Enganchar
	// ------------------------------------------------------------------

	private void tryAttach(Minecraft client, LocalPlayer player) {
		BlockHitResult hit = findAnchor(client.level, player);
		if (hit == null) {
			cooldown = 8; // no había dónde engancharse; reintentar en un ratito
			return;
		}
		physics.attach(toVec(hit.getLocation()), bodyPosition(player));
		anchorBlock = hit.getBlockPos();
		webOnRight = isAnchorOnRight(player, physics.anchor());
		WebSounds.shoot();
		stickSoundCountdown = 3;
		launchTicks = 0;
		mode = Mode.SWING;
		ticksInMode = 0;
		groundTicks = 0;
		leftGround = !player.onGround();

		// Tirón inicial hacia el ancla (como el "zip" del juego). Desde el suelo, además, te despega.
		Vec dir = physics.anchor().sub(bodyPosition(player)).normalized();
		Vec3 cur = player.getDeltaMovement();
		double up = player.onGround() ? LAUNCH_FROM_GROUND : 0.0;
		player.setDeltaMovement(
				cur.x + dir.x() * ATTACH_PULL,
				cur.y + dir.y() * ATTACH_PULL + up,
				cur.z + dir.z() * ATTACH_PULL);
	}

	/**
	 * Busca un punto de anclaje: primero hacia donde mirás (si mirás hacia arriba),
	 * y si no, probando varios ángulos hacia adelante y arriba.
	 */
	private BlockHitResult findAnchor(Level level, LocalPlayer player) {
		Vec3 eye = player.getEyePosition();
		boolean thirdPerson = !FirstPersonArms.isFirstPerson();

		// Si estás mirando hacia arriba, se respeta exactamente hacia donde apuntás.
		if (player.getXRot() < -15.0f) {
			BlockHitResult aimed = rayAnchor(level, player, eye, player.getLookAngle());
			if (aimed != null) {
				return aimed;
			}
		}

		// En primera persona solo se busca justo adelante; en tercera se prueba también hacia los
		// costados (ayuda de apuntado), primero lo más cercano a hacia donde mirás.
		double[] yawOffsets = thirdPerson
				? new double[] { 0, 12, -12, 25, -25, 40, -40, 55, -55 }
				: new double[] { 0 };
		for (double offset : yawOffsets) {
			double yaw = Math.toRadians(player.getYRot() + offset);
			double fwdX = -Math.sin(yaw);
			double fwdZ = Math.cos(yaw);
			for (double angleDeg : ANCHOR_ANGLES) {
				double a2 = Math.toRadians(angleDeg);
				Vec3 dir = new Vec3(fwdX * Math.cos(a2), Math.sin(a2), fwdZ * Math.cos(a2));
				BlockHitResult hit = rayAnchor(level, player, eye, dir);
				if (hit != null) {
					return hit;
				}
			}
		}
		return null;
	}

	private BlockHitResult rayAnchor(Level level, LocalPlayer player, Vec3 eye, Vec3 dir) {
		Vec3 end = eye.add(dir.scale(MAX_RANGE));
		BlockHitResult hit = level.clip(new ClipContext(
				eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		if (hit.getType() != HitResult.Type.BLOCK) {
			return null;
		}
		Vec3 p = hit.getLocation();
		if (p.distanceTo(eye) < MIN_ANCHOR_DISTANCE) {
			return null;
		}
		if (p.y < eye.y + MIN_ANCHOR_HEIGHT) {
			return null;
		}
		return hit;
	}

	// ------------------------------------------------------------------
	// Columpiarse
	// ------------------------------------------------------------------

	private void tickSwing(Minecraft client, LocalPlayer player, boolean wantsSwing, boolean blocked,
			boolean jumpPressed) {
		ticksInMode++;

		boolean anchorGone = client.level.getBlockState(anchorBlock).isAir();
		if (blocked || anchorGone) {
			endAll(player);
			return;
		}
		if (!wantsSwing) {
			release(player);
			return;
		}

		// Si tocás el suelo un rato, se suelta sola la telaraña (pero recién después de haber despegado).
		if (!player.onGround()) {
			leftGround = true;
		}
		groundTicks = player.onGround() ? groundTicks + 1 : 0;
		if (leftGround && ticksInMode > 6 && groundTicks > 3) {
			endAll(player);
			return;
		}
		if (!leftGround && ticksInMode > 15) {
			endAll(player);
			return;
		}

		if (jumpPressed) {
			handleJump(player);
		}

		Vec velocity = toVec(player.getDeltaMovement());
		Vec trueVelocity = player.onGround() ? velocity : SwingPhysics.undoVanillaAirPhysics(velocity);

		// Control: W recoge la cuerda (te acerca y acelera), S la suelta (bajás), A y D te desvían.
		if (client.options.keyUp.isDown()) {
			physics.reel(-REEL_IN);
		}
		if (client.options.keyDown.isDown()) {
			physics.reel(REEL_OUT);
		}
		trueVelocity = steer(client, player, trueVelocity);

		// Ayuda para no rozar el suelo: si vas bajando y el suelo está cerca, la telaraña se acorta sola.
		if (!player.onGround() && trueVelocity.y() < 0.05) {
			double clearance = groundClearance(player);
			if (clearance < GROUND_ASSIST_DIST) {
				physics.reel(-GROUND_ASSIST_REEL * (GROUND_ASSIST_DIST - clearance));
			}
		}

		Vec out = physics.swingStep(bodyPosition(player), trueVelocity);

		player.setDeltaMovement(out.x(), out.y(), out.z());
		player.resetFallDistance();
		ClientPlayNetworking.send(new SwingStatePayload(true));

		WebRopeRenderer.show(physics.anchor(), webOnRight, ticksInMode >= THROW_TICKS);
	}

	private static void startTrickWithSound(SwingProcedural.Trick trick) {
		SwingProcedural.startTrick(trick);
		WebSounds.trick();
	}

	private void tryZip(Minecraft client, LocalPlayer player) {
		Vec3 eye = player.getEyePosition();
		Vec3 end = eye.add(player.getLookAngle().scale(ZIP_RANGE));
		BlockHitResult hit = client.level.clip(new ClipContext(
				eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		if (hit.getType() != HitResult.Type.BLOCK || hit.getLocation().distanceTo(eye) < ZIP_MIN_DISTANCE) {
			return;
		}
		zipTarget = toVec(hit.getLocation());
		WebSounds.zip();
		stickSoundCountdown = 6;
		mode = Mode.ZIP;
		ticksInMode = 0;
		launchTicks = 0;
		SwingProcedural.cancelTrick();
	}

	private void tickZip(Minecraft client, LocalPlayer player, boolean blocked) {
		ticksInMode++;
		Vec pos = toVec(player.position()).add(new Vec(0, 0.9, 0));
		Vec toTarget = zipTarget.sub(pos);
		double dist = toTarget.length();
		if (blocked || dist < ZIP_ARRIVE_DISTANCE || ticksInMode > ZIP_MAX_TICKS
				|| (ticksInMode > 4 && player.horizontalCollision)) {
			endZip(player);
			return;
		}
		Vec dir = toTarget.scale(1.0 / dist);
		double speed = Math.min(ZIP_MAX_SPEED, 0.6 + 0.2 * ticksInMode);
		player.setDeltaMovement(dir.x() * speed, dir.y() * speed, dir.z() * speed);
		player.resetFallDistance();
		ClientPlayNetworking.send(new SwingStatePayload(true));
		WebRopeRenderer.showZip(zipTarget);
	}

	/** Al llegar, seguís con la inercia hacia arriba y, si hay espacio, hacés una acrobacia. */
	private void endZip(LocalPlayer player) {
		Vec3 v = player.getDeltaMovement();
		player.setDeltaMovement(v.x * 0.85, Math.max(v.y, 0) * 0.85 + 0.35, v.z * 0.85);
		mode = Mode.CARRY;
		ticksInMode = 0;
		cooldown = 6;
		launchTicks = 0;
		if (RANDOM.nextDouble() < 0.7 && clearBelow(player)) {
			startTrickWithSound(pickTrick(player, toVec(player.getDeltaMovement())));
		}
	}

	/** Distancia hasta el suelo debajo tuyo (hasta 6 bloques); 99 si no hay. */
	private static double groundClearance(LocalPlayer player) {
		Vec3 from = player.position();
		BlockHitResult down = Minecraft.getInstance().level.clip(new ClipContext(
				from, from.add(0, -6, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		if (down.getType() != HitResult.Type.BLOCK) {
			return 99;
		}
		return from.y - down.getLocation().y;
	}

	private static final java.util.Random RANDOM = new java.util.Random();

	/** Hay al menos 7 bloques de aire debajo (para no hacer una voltereta contra el suelo). */
	private static boolean clearBelow(LocalPlayer player) {
		Minecraft mc = Minecraft.getInstance();
		Vec3 from = player.position();
		BlockHitResult down = mc.level.clip(new ClipContext(
				from, from.add(0, -7, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		return down.getType() != HitResult.Type.BLOCK;
	}

	/** Elige una acrobacia con variedad; si te movés de costado, prefiere el giro lateral. */
	private static SwingProcedural.Trick pickTrick(LocalPlayer player, Vec velocity) {
		double yaw = Math.toRadians(player.yBodyRot);
		double vr = velocity.x() * -Math.cos(yaw) + velocity.z() * -Math.sin(yaw);
		double speed = velocity.length();
		SwingProcedural.Trick[] all = SwingProcedural.Trick.values();
		double[] w = new double[all.length];
		for (int i = 0; i < all.length; i++) {
			switch (all[i]) {
				case FRONT_FLIP -> w[i] = 25;
				case BACK_FLIP -> w[i] = 15;
				case DOUBLE_FRONT -> w[i] = speed > 1.2 ? 12 : 0;
				case ROLL_LEFT -> w[i] = vr < -0.15 ? 35 : 6;
				case ROLL_RIGHT -> w[i] = vr > 0.15 ? 35 : 6;
				case SPIN -> w[i] = 14;
				case FRONT_TWIST -> w[i] = speed > 1.0 ? 10 : 3;
				case BACK_TWIST -> w[i] = speed > 1.0 ? 10 : 3;
				case DOUBLE_BACK -> w[i] = speed > 1.2 ? 9 : 0;
				case CARTWHEEL_FLIP -> w[i] = Math.abs(vr) > 0.15 ? 14 : 4;
				case TRIPLE_SPIN -> w[i] = speed > 1.1 ? 8 : 2;
			}
		}
		double total = 0;
		for (double x : w) {
			total += x;
		}
		double r = RANDOM.nextDouble() * total;
		for (int i = 0; i < all.length; i++) {
			r -= w[i];
			if (r <= 0) {
				return all[i];
			}
		}
		return SwingProcedural.Trick.FRONT_FLIP;
	}

	private void release(LocalPlayer player) {
		Vec velocity = toVec(player.getDeltaMovement());
		Vec trueVelocity = player.onGround() ? velocity : SwingPhysics.undoVanillaAirPhysics(velocity);

		// Un toque muy corto no da impulso extra.
		int ticksInModeBeforeRelease = ticksInMode;
		Vec out = ticksInMode > 4 ? SwingPhysics.releaseLaunch(trueVelocity) : trueVelocity;
		player.setDeltaMovement(out.x(), out.y(), out.z());

		WebSounds.release();
		mode = Mode.CARRY;
		ticksInMode = 0;
		cooldown = 4;
		launchTicks = ticksInModeBeforeRelease > 4 ? LAUNCH_ANIM_TICKS : 0;

		// Acrobacia automática al soltar (si hay velocidad, vas subiendo o plano y hay espacio abajo).
		if (ticksInModeBeforeRelease > 12 && out.length() > 0.8 && out.y() > -0.25
				&& RANDOM.nextDouble() < 0.85 && clearBelow(player)) {
			startTrickWithSound(pickTrick(player, out));
		}
	}

	// ------------------------------------------------------------------
	// Inercia después de soltar
	// ------------------------------------------------------------------

	private void tickCarry(Minecraft client, LocalPlayer player, boolean wantsSwing, boolean blocked) {
		ticksInMode++;

		if (player.onGround() || blocked || ticksInMode > CARRY_MAX_TICKS) {
			endAll(player);
			return;
		}

		// Se puede encadenar: apretar de nuevo la tecla lanza otra telaraña.
		if (wantsSwing && cooldown == 0) {
			tryAttach(client, player);
			if (mode == Mode.SWING) {
				return;
			}
		}

		if (ticksInMode <= CARRY_PHYSICS_TICKS) {
			Vec trueVelocity = SwingPhysics.undoVanillaAirPhysics(toVec(player.getDeltaMovement()));
			Vec out = SwingPhysics.carryStep(trueVelocity);
			player.setDeltaMovement(out.x(), out.y(), out.z());
		}

		// Sin daño por caída hasta que aterrices.
		player.resetFallDistance();
		ClientPlayNetworking.send(new SwingStatePayload(true));
	}

	private void endAll(LocalPlayer player) {
		mode = Mode.NONE;
		ticksInMode = 0;
		groundTicks = 0;
		cooldown = 4;
	}

	// ------------------------------------------------------------------
	// Utilidades
	// ------------------------------------------------------------------

	/**
	 * Espacio mientras te columpiás.
	 *  - En el suelo: te impulsa hacia arriba (doble toque = más fuerte).
	 *  - En el aire: un doble toque da un impulso hacia donde ya te movés.
	 */
	private void handleJump(LocalPlayer player) {
		boolean doubleTap = (tickCounter - lastJumpPressTick) <= DOUBLE_TAP_TICKS;
		lastJumpPressTick = tickCounter;

		Vec3 v = player.getDeltaMovement();

		if (player.onGround()) {
			Vec toAnchor = physics.anchor().sub(bodyPosition(player)).normalized();
			double up = doubleTap ? GROUND_PUSH_UP_DOUBLE : GROUND_PUSH_UP;
			player.setDeltaMovement(
					v.x + toAnchor.x() * GROUND_PUSH_PULL,
					up,
					v.z + toAnchor.z() * GROUND_PUSH_PULL);
			groundTicks = 0;
			// Evita que la mecánica de "tocaste el suelo, se suelta sola" corte justo este salto.
			ticksInMode = Math.min(ticksInMode, 3);
			lastJumpPressTick = -1000; // el doble toque ya se usó
			return;
		}

		if (doubleTap && boostCooldown == 0) {
			double h = Math.sqrt(v.x * v.x + v.z * v.z);
			double dx;
			double dz;
			if (h > 0.05) {
				dx = v.x / h;
				dz = v.z / h;
			} else {
				double yaw = Math.toRadians(player.getYRot());
				dx = -Math.sin(yaw);
				dz = Math.cos(yaw);
			}
			player.setDeltaMovement(
					v.x + dx * AIR_BOOST_FORWARD,
					v.y + AIR_BOOST_UP,
					v.z + dz * AIR_BOOST_FORWARD);
			boostCooldown = BOOST_COOLDOWN_TICKS;
			lastJumpPressTick = -1000;
		}
	}

	/** Empuja de costado con A y D, relativo a hacia dónde mirás. */
	private static Vec steer(Minecraft client, LocalPlayer player, Vec v) {
		double side = 0;
		if (client.options.keyRight.isDown()) {
			side += 1;
		}
		if (client.options.keyLeft.isDown()) {
			side -= 1;
		}
		if (side == 0) {
			return v;
		}
		double yaw = Math.toRadians(player.getYRot());
		// Vector "derecha" del jugador en el plano horizontal.
		double rx = -Math.cos(yaw);
		double rz = -Math.sin(yaw);
		return new Vec(v.x() + rx * side * STEER_ACCEL, v.y(), v.z() + rz * side * STEER_ACCEL);
	}

	/**
	 * Inclinación hacia el costado según hacia dónde te movés de lado (con un poco de histéresis).
	 * Moverte a la izquierda deja los pies hacia la derecha (+1) y al revés (-1).
	 */
	private int bank = 0;

	private int bankFor(LocalPlayer player) {
		if (mode != Mode.SWING) {
			bank = 0;
			return 0;
		}
		double yaw = Math.toRadians(player.yBodyRot);
		double rightX = -Math.cos(yaw);
		double rightZ = -Math.sin(yaw);
		Vec3 v = player.getDeltaMovement();
		double lateral = v.x * rightX + v.z * rightZ;
		if (lateral < -BANK_ENTER) {
			bank = 1;
		} else if (lateral > BANK_ENTER) {
			bank = -1;
		} else if (Math.abs(lateral) < BANK_EXIT) {
			bank = 0;
		}
		return bank;
	}

	/**
	 * La mano vacía de Minecraft no se dibuja si el jugador es invisible. Lo hacemos solo en el cliente,
	 * solo en primera persona y solo mientras te balanceás; al terminar se restaura el valor original.
	 */
	private void updateHandHidden(LocalPlayer player) {
		boolean want = (mode == Mode.SWING || mode == Mode.ZIP) && FirstPersonArms.isFirstPerson();
		if (want && !handHidden) {
			wasInvisible = player.isInvisible();
			player.setInvisible(true);
			handHidden = true;
		} else if (!want && handHidden) {
			player.setInvisible(wasInvisible);
			handHidden = false;
		}
	}

	/** Dónde está el punto de anclaje respecto a donde mirás: derecha (true) o izquierda. */
	private static boolean isAnchorOnRight(LocalPlayer player, Vec anchor) {
		double yaw = Math.toRadians(player.getYRot());
		double rightX = -Math.cos(yaw);
		double rightZ = -Math.sin(yaw);
		Vec toAnchor = anchor.sub(toVec(player.position()));
		return toAnchor.x() * rightX + toAnchor.z() * rightZ >= 0;
	}

	private static Vec bodyPosition(LocalPlayer player) {
		Vec3 p = player.position();
		return new Vec(p.x, p.y + BODY_OFFSET, p.z);
	}

	private static Vec toVec(Vec3 v) {
		return new Vec(v.x, v.y, v.z);
	}

	/** Dibuja la telaraña como una línea de partículas desde el ancla hasta el jugador. */
	private void spawnRope(Level level, Vec body) {
		Vec anchor = physics.anchor();
		Vec delta = body.sub(anchor);
		double length = delta.length();
		if (length < 0.5) {
			return;
		}
		int count = (int) Math.min(50, Math.ceil(length / 0.8));
		for (int i = 0; i <= count; i++) {
			double t = (double) i / count;
			level.addParticle(ParticleTypes.CLOUD,
					anchor.x() + delta.x() * t,
					anchor.y() + delta.y() * t,
					anchor.z() + delta.z() * t,
					0, 0, 0);
		}
	}
}
