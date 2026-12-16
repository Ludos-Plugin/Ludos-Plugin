package fr.ludos.games.sheepwars.roles;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.BoundingBox;

import fr.ludos.core.game.GameEvents;
import fr.ludos.core.item.SpecialItemInterface;
import fr.ludos.core.structure.Structure;
import fr.ludos.games.sheepwars.SheepwarsGame;
import fr.ludos.roles.harvester.HarvesterRole;
import fr.ludos.roles.harvester.items.HarvesterPick;

/**
 * Sheepwars bonus of the Harvester: while holding his Pick, he slowly rebuilds the blocks
 * of his own ship destroyed by explosions around him.
 */
public class HarvesterRepairBonus extends GameEvents {
	public static final String ID = "sheepwars_harvester_repair_bonus";

	/** Distance (in blocks) around the Harvester in which blocks are repaired. */
	private static final double REPAIR_RANGE = 8.0;
	/** Blocks repaired per Harvester at each repair step. */
	private static final int BLOCKS_PER_STEP = 2;
	/** Time between two repair steps, in ticks (20 ticks = 1 second). */
	private static final long REPAIR_PERIOD_TICKS = 20L;

	private final SheepwarsGame sheepwars;
	/** Original state of the ship blocks destroyed by explosions, by location. */
	private final Map<Location, BlockData> destroyedBlocks = new HashMap<>();
	private BukkitTask task;

	public HarvesterRepairBonus(SheepwarsGame game) {
		super(game);
		this.sheepwars = game;
	}

	@Override
	protected void onStart() {
		super.onStart();
		task = new BukkitRunnable() {
			@Override
			public void run() {
				repairAround();
			}
		}.runTaskTimer(plugin(), REPAIR_PERIOD_TICKS, REPAIR_PERIOD_TICKS);
	}

	@Override
	protected void onStop() {
		super.onStop();
		if (task != null) {
			task.cancel();
			task = null;
		}
		destroyedBlocks.clear();
	}

	/**
	 * Remembers the ship blocks destroyed by explosions, to be able to rebuild them.
	 *
	 * @param event The explosion event
	 */
	@EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
	public void onExplosion(EntityExplodeEvent event) {
		World world = sheepwars.worldManager().getWorld();
		if (world == null || ! world.equals(event.getLocation().getWorld())) return;

		Structure redShip = sheepwars.redShip();
		Structure blueShip = sheepwars.blueShip();

		for (Block block : event.blockList()) {
			Location location = block.getLocation();
			Location center = location.clone().add(0.5, 0.5, 0.5);
			boolean onShip = (redShip != null && redShip.contains(center))
				|| (blueShip != null && blueShip.contains(center));
			if (! onShip) continue;

			// Keep the original state if the block was already destroyed once
			destroyedBlocks.putIfAbsent(location, block.getBlockData().clone());
		}
	}

	private void repairAround() {
		if (destroyedBlocks.isEmpty()) return;

		World world = sheepwars.worldManager().getWorld();
		if (world == null) return;

		for (Player harvester : world.getPlayers()) {
			if (! canRepair(harvester)) continue;

			Structure ship = sheepwars.teamController().getShipOf(harvester);
			if (ship == null) continue;

			repairShipAround(harvester, ship);
		}
	}

	private boolean canRepair(Player player) {
		if (player.getGameMode() == GameMode.SPECTATOR) return false;
		if (! sheepwars.group().isPlayer(player)) return false;
		if (! sheepwars.ludos().roleManager().isPlayerRole(player, HarvesterRole.ID)) return false;

		ItemStack held = player.getInventory().getItemInMainHand();
		return HarvesterPick.ID.equals(SpecialItemInterface.getSpecialItemTypeId(held, sheepwars));
	}

	private void repairShipAround(Player harvester, Structure ship) {
		Location position = harvester.getLocation();
		List<Location> candidates = new ArrayList<>();

		Iterator<Map.Entry<Location, BlockData>> iterator = destroyedBlocks.entrySet().iterator();
		while (iterator.hasNext()) {
			Map.Entry<Location, BlockData> entry = iterator.next();
			Location location = entry.getKey();
			Block block = location.getBlock();

			// Already rebuilt by a player: nothing to repair anymore
			if (! block.getType().isAir() && ! block.isLiquid()) {
				iterator.remove();
				continue;
			}

			if (! ship.contains(location.clone().add(0.5, 0.5, 0.5))) continue;
			if (location.distanceSquared(position) > REPAIR_RANGE * REPAIR_RANGE) continue;

			candidates.add(location);
		}

		candidates.sort(Comparator.comparingDouble(location -> location.distanceSquared(position)));

		int repaired = 0;
		for (Location location : candidates) {
			if (repaired >= BLOCKS_PER_STEP) break;
			// Do not rebuild a block inside a player
			if (isOccupied(location)) continue;

			BlockData data = destroyedBlocks.remove(location);
			if (data == null) continue;

			location.getBlock().setBlockData(data, false);
			Location effectLocation = location.clone().add(0.5, 0.5, 0.5);
			location.getWorld().spawnParticle(Particle.VILLAGER_HAPPY, effectLocation, 5, 0.3, 0.3, 0.3);
			location.getWorld().playSound(effectLocation, Sound.BLOCK_WOOD_PLACE, 0.6f, 1.2f);
			repaired++;
		}
	}

	private boolean isOccupied(Location blockLocation) {
		BoundingBox blockBox = BoundingBox.of(blockLocation.getBlock());
		for (Player player : blockLocation.getWorld().getPlayers()) {
			if (player.getBoundingBox().overlaps(blockBox)) return true;
		}
		return false;
	}
}
