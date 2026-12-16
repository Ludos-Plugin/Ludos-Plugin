package fr.ludos.games.sheepwars.roles;

import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.EntityEffect;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.entity.Sheep;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import fr.ludos.core.game.GameEvents;
import fr.ludos.games.sheepwars.SheepwarsGame;
import fr.ludos.games.sheepwars.items.AbstractSheep;
import fr.ludos.roles.rampart.RampartRole;

/**
 * Sheepwars bonus of the Rampart: an enemy sheep flying close to his raised shield triggers right there,
 * before reaching the ship. The shield itself already protects the Rampart and nearby allies from the blast.
 */
public class RampartSheepBonus extends GameEvents {
	public static final String ID = "sheepwars_rampart_sheep_bonus";

	/** Distance (in blocks) at which a raised shield stops an enemy sheep. */
	private static final double INTERCEPT_RANGE = 3.0;
	/** How often sheep are checked, in ticks. */
	private static final long CHECK_PERIOD_TICKS = 2L;

	private final SheepwarsGame sheepwars;
	private BukkitTask task;

	public RampartSheepBonus(SheepwarsGame game) {
		super(game);
		this.sheepwars = game;
	}

	@Override
	protected void onStart() {
		super.onStart();
		task = new BukkitRunnable() {
			@Override
			public void run() {
				interceptSheep();
			}
		}.runTaskTimer(plugin(), 0L, CHECK_PERIOD_TICKS);
	}

	@Override
	protected void onStop() {
		super.onStop();
		if (task != null) {
			task.cancel();
			task = null;
		}
	}

	private void interceptSheep() {
		World world = sheepwars.worldManager().getWorld();
		if (world == null) return;

		for (Sheep sheep : world.getEntitiesByClass(Sheep.class)) {
			UUID ownerId = AbstractSheep.getOwnerId(sheep);
			if (ownerId == null) continue; // Not a sheep in flight

			for (Player rampart : world.getPlayers()) {
				if (! isShieldUp(rampart)) continue;
				if (rampart.getLocation().distanceSquared(sheep.getLocation()) > INTERCEPT_RANGE * INTERCEPT_RANGE) continue;
				if (! isEnemySheep(rampart, ownerId)) continue;

				if (AbstractSheep.triggerNow(sheep)) {
					rampart.playEffect(EntityEffect.SHIELD_BLOCK);
				}
				break;
			}
		}
	}

	private boolean isShieldUp(Player player) {
		if (player.getGameMode() == GameMode.SPECTATOR) return false;
		if (! sheepwars.group().isPlayer(player)) return false;
		if (! sheepwars.ludos().roleManager().isPlayerRole(player, RampartRole.ID)) return false;
		return player.isBlocking() && player.getCooldown(Material.SHIELD) <= 0;
	}

	private boolean isEnemySheep(Player rampart, UUID ownerId) {
		if (ownerId.equals(rampart.getUniqueId())) return false;
		return ! sheepwars.teamController().arePlayersAllies(rampart, Bukkit.getOfflinePlayer(ownerId));
	}
}
