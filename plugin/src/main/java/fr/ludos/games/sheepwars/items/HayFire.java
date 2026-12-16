package fr.ludos.games.sheepwars.items;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import fr.ludos.core.Ludos;

/**
 * A fire that only burns the hay laid by the {@link HaySheep}.
 * <p>
 * Fire does not spread in Sheepwars (the {@code doFireTick} game rule is off, to protect the wooden ships),
 * so the hay is burnt here instead: hay touching lava or fire catches fire, the fire spreads from hay to hay,
 * and burnt hay disappears.
 */
public class HayFire {

	/** Time between two fire steps, in ticks (20 ticks = 1 second). */
	private static final long STEP_TICKS = 10L;
	/** Minimum time a hay block burns before disappearing, in ticks. */
	private static final int MIN_BURN_TICKS = 40;
	/** Maximum time a hay block burns before disappearing, in ticks. */
	private static final int MAX_BURN_TICKS = 80;
	/** Chance, at each step, that a burning hay block sets fire to each neighbouring hay block. */
	private static final double SPREAD_CHANCE = 0.35;
	/** How long entities touching burning hay are set on fire, in ticks. */
	private static final int ENTITY_FIRE_TICKS = 60;

	private static final BlockFace[] FACES = {
		BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST
	};

	/** Hay blocks laid by the Hay Sheep, that can burn. */
	private final Set<Block> hay = new HashSet<>();
	/** Burning hay blocks, with the ticks left before they disappear. */
	private final Map<Block, Integer> burning = new HashMap<>();

	private BukkitTask task;

	/**
	 * Makes a hay block flammable.
	 * @param block The hay block
	 */
	public void track(Block block) {
		hay.add(block);
		startIfNeeded();
	}

	private void startIfNeeded() {
		if (task != null) return;
		task = new BukkitRunnable() {
			@Override
			public void run() {
				step();
			}
		}.runTaskTimer(JavaPlugin.getPlugin(Ludos.class), STEP_TICKS, STEP_TICKS);
	}

	private void stop() {
		if (task != null) {
			task.cancel();
			task = null;
		}
		hay.clear();
		burning.clear();
	}

	private void step() {
		// Forget the hay of worlds that no longer exist (game over) and the hay that is gone (exploded, mined...)
		hay.removeIf(block -> Bukkit.getWorld(block.getWorld().getUID()) == null || block.getType() != Material.HAY_BLOCK);
		burning.keySet().retainAll(hay);

		if (hay.isEmpty()) {
			stop();
			return;
		}

		igniteNextToFire();
		burn();
	}

	/** Hay touching lava or fire catches fire. */
	private void igniteNextToFire() {
		for (Block block : hay) {
			if (burning.containsKey(block)) continue;

			for (BlockFace face : FACES) {
				Material neighbour = block.getRelative(face).getType();
				if (neighbour == Material.LAVA || neighbour == Material.FIRE || neighbour == Material.SOUL_FIRE) {
					ignite(block);
					break;
				}
			}
		}
	}

	private void ignite(Block block) {
		int burnTicks = ThreadLocalRandom.current().nextInt(MIN_BURN_TICKS, MAX_BURN_TICKS + 1);
		burning.putIfAbsent(block, burnTicks);
	}

	/** Burning hay spreads the fire to the hay around, then disappears. */
	private void burn() {
		ThreadLocalRandom random = ThreadLocalRandom.current();
		List<Block> burnt = new ArrayList<>();
		List<Block> spreadTo = new ArrayList<>();

		for (Map.Entry<Block, Integer> entry : burning.entrySet()) {
			Block block = entry.getKey();
			Location center = block.getLocation().add(0.5, 0.5, 0.5);

			// Flames
			block.getWorld().spawnParticle(Particle.FLAME, center, 4, 0.4, 0.4, 0.4, 0.01);
			if (random.nextDouble() < 0.1) {
				block.getWorld().playSound(center, Sound.BLOCK_FIRE_AMBIENT, 0.6f, 1.0f);
			}

			// Entities on or in the burning hay catch fire
			for (Entity entity : block.getWorld().getNearbyEntities(center, 0.9, 1.2, 0.9)) {
				if (entity instanceof LivingEntity living) {
					living.setFireTicks(Math.max(living.getFireTicks(), ENTITY_FIRE_TICKS));
				}
			}

			// Spread to the hay around
			for (BlockFace face : FACES) {
				Block neighbour = block.getRelative(face);
				if (hay.contains(neighbour) && ! burning.containsKey(neighbour) && random.nextDouble() < SPREAD_CHANCE) {
					spreadTo.add(neighbour);
				}
			}

			int ticksLeft = entry.getValue() - (int) STEP_TICKS;
			if (ticksLeft <= 0) {
				burnt.add(block);
			} else {
				entry.setValue(ticksLeft);
			}
		}

		spreadTo.forEach(this::ignite);

		for (Block block : burnt) {
			burning.remove(block);
			hay.remove(block);
			block.setType(Material.AIR);
			Location center = block.getLocation().add(0.5, 0.5, 0.5);
			block.getWorld().spawnParticle(Particle.SMOKE_LARGE, center, 3, 0.3, 0.3, 0.3, 0.01);
		}
	}
}
