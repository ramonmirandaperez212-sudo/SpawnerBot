package com.example.spawnerbot;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

import java.util.Comparator;
import java.util.List;

/**
 * Numpad 7 = save spawner 1 (the spot you are standing on)
 * Numpad 8 = save spawner 2
 * Numpad 9 = start / stop
 *
 * Loop: walk to spawner spot -> swing at cave spiders (only when the attack
 * cooldown is full) -> when none are left for a moment, walk to the other spawner.
 */
public class SpawnerBotClient implements ClientModInitializer {

	private static final KeyMapping.Category CATEGORY =
			KeyMapping.Category.register(Identifier.fromNamespaceAndPath("spawnerbot", "main"));

	private static KeyMapping toggleKey;
	private static KeyMapping save1Key;
	private static KeyMapping save2Key;

	private final Vec3[] spots = new Vec3[2];
	private boolean running = false;
	private int current = 0;
	private int emptyTicks = 0;
	private int stuckTicks = 0;
	private Vec3 lastPos = Vec3.ZERO;

	private static final double ARRIVE_DIST = 1.2;      // how close to the saved spot counts as "there"
	private static final double REACH = 3.0;            // melee reach
	private static final double SPIDER_SEARCH = 6.0;    // how far from you to look for cave spiders
	private static final int LEAVE_AFTER_TICKS = 100;   // 5 seconds with no spiders -> go to next spawner

	@Override
	public void onInitializeClient() {
		toggleKey = KeyMappingHelper.registerKeyMapping(
				new KeyMapping("key.spawnerbot.toggle", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_KP_9, CATEGORY));
		save1Key = KeyMappingHelper.registerKeyMapping(
				new KeyMapping("key.spawnerbot.save1", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_KP_7, CATEGORY));
		save2Key = KeyMappingHelper.registerKeyMapping(
				new KeyMapping("key.spawnerbot.save2", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_KP_8, CATEGORY));

		ClientTickEvents.END_CLIENT_TICK.register(this::tick);
	}

	private void msg(Minecraft mc, String text) {
		if (mc.player != null) {
			mc.player.displayClientMessage(Component.literal("[SpawnerBot] " + text), true);
		}
	}

	private void tick(Minecraft mc) {
		LocalPlayer player = mc.player;
		if (player == null || mc.level == null) {
			stop(mc, false);
			return;
		}

		while (save1Key.consumeClick()) {
			spots[0] = player.position();
			msg(mc, "Spawner 1 saved");
		}
		while (save2Key.consumeClick()) {
			spots[1] = player.position();
			msg(mc, "Spawner 2 saved");
		}
		while (toggleKey.consumeClick()) {
			if (running) {
				stop(mc, true);
			} else if (spots[0] == null || spots[1] == null) {
				msg(mc, "Save both spawners first (Numpad 7 and 8)");
			} else {
				running = true;
				current = 0;
				emptyTicks = 0;
				stuckTicks = 0;
				msg(mc, "Started");
			}
		}

		if (!running) return;

		// Pause while a menu/chat is open
		if (mc.screen != null) {
			releaseKeys(mc);
			return;
		}

		Vec3 target = spots[current];
		Vec3 pos = player.position();

		// 1) Cave spider in range? Fight it (stand still).
		LivingEntity spider = findSpider(mc, player);
		if (spider != null && flatDistance(pos, target) <= ARRIVE_DIST + 1.5) {
			releaseKeys(mc);
			emptyTicks = 0;
			faceEntity(player, spider);

			boolean inReach = spider.getBoundingBox().distanceToSqr(player.getEyePosition()) <= REACH * REACH;
			if (inReach && player.getAttackStrengthScale(0.5f) >= 1.0f) {
				mc.gameMode.attack(player, spider);
				player.swing(InteractionHand.MAIN_HAND);
			}
			return;
		}

		// 2) Not at the spawner yet: walk there.
		if (flatDistance(pos, target) > ARRIVE_DIST) {
			walkTo(mc, player, target);
			return;
		}

		// 3) At the spawner, no spiders: wait a bit, then move on.
		releaseKeys(mc);
		emptyTicks++;
		if (emptyTicks >= LEAVE_AFTER_TICKS) {
			current = 1 - current;
			emptyTicks = 0;
			stuckTicks = 0;
			msg(mc, "Heading to spawner " + (current + 1));
		}
	}

	private LivingEntity findSpider(Minecraft mc, LocalPlayer player) {
		AABB box = player.getBoundingBox().inflate(SPIDER_SEARCH);
		List<LivingEntity> list = mc.level.getEntitiesOfClass(LivingEntity.class, box,
				e -> e.isAlive() && e.getType() == EntityType.CAVE_SPIDER);
		return list.stream()
				.min(Comparator.comparingDouble(e -> e.distanceToSqr(player)))
				.orElse(null);
	}

	private double flatDistance(Vec3 a, Vec3 b) {
		double dx = a.x - b.x;
		double dz = a.z - b.z;
		return Math.sqrt(dx * dx + dz * dz);
	}

	private void faceEntity(LocalPlayer player, LivingEntity e) {
		Vec3 eye = player.getEyePosition();
		Vec3 t = e.getBoundingBox().getCenter();
		lookAt(player, t.x - eye.x, t.y - eye.y, t.z - eye.z);
	}

	private void lookAt(LocalPlayer player, double dx, double dy, double dz) {
		double flat = Math.sqrt(dx * dx + dz * dz);
		float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
		float pitch = (float) -Math.toDegrees(Math.atan2(dy, flat));
		player.setYRot(yaw);
		player.setXRot(pitch);
	}

	private void walkTo(Minecraft mc, LocalPlayer player, Vec3 target) {
		Vec3 pos = player.position();
		lookAt(player, target.x - pos.x, 0, target.z - pos.z);
		mc.options.keyUp.setDown(true);
		mc.options.keyJump.setDown(player.horizontalCollision);

		// Stuck detection: if barely moved for 3 seconds, give up on this leg and flip.
		if (pos.distanceToSqr(lastPos) < 0.0004) {
			stuckTicks++;
		} else {
			stuckTicks = 0;
		}
		lastPos = pos;
		if (stuckTicks > 60) {
			releaseKeys(mc);
			stuckTicks = 0;
			msg(mc, "Stuck - stopped. Press Numpad 9 to restart");
			running = false;
		}
	}

	private void releaseKeys(Minecraft mc) {
		mc.options.keyUp.setDown(false);
		mc.options.keyJump.setDown(false);
	}

	private void stop(Minecraft mc, boolean announce) {
		if (running && announce) msg(mc, "Stopped");
		running = false;
		if (mc.options != null) releaseKeys(mc);
	}
}
