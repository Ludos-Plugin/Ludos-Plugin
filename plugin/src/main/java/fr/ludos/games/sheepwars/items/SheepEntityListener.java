package fr.ludos.games.sheepwars.items;

import java.util.UUID;

import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Sheep;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;

import fr.ludos.games.sheepwars.SheepwarsGame;

/**
 * Event handlers shared by every sheep type.
 * <p>
 * Registered once per game (not once per sheep type, which would apply them several times),
 * and limited to the game's world, so other games on the server are not affected.
 */
public class SheepEntityListener implements Listener {

	/** Damage multiplier for sheep damage (explosions...) taken by players other than the owner. */
	private static final double SHEEP_DAMAGE_MULTIPLIER = 0.25;

	private final SheepwarsGame game;

	public SheepEntityListener(SheepwarsGame game) {
		this.game = game;
	}

	private boolean isInGameWorld(Entity entity) {
		World world = game.worldManager().getWorld();
		return world != null && world.equals(entity.getWorld());
	}

	/**
	 * Prevents sheep from dropping wool or mutton when they die.
	 *
	 * @param event
	 */
	@EventHandler
	public void onSheepDeath(EntityDeathEvent event) {
		if (! (event.getEntity() instanceof Sheep)) return;
		if (! isInGameWorld(event.getEntity())) return;

		event.getDrops().clear();
	}

	/**
	 * Sheep in flight cannot die before landing (fall, suffocation, fire, hits...),
	 * otherwise their effect would never trigger. Only the void can still kill them.
	 *
	 * @param event
	 */
	@EventHandler(ignoreCancelled = true)
	public void onFlyingSheepDamaged(EntityDamageEvent event) {
		if (! (event.getEntity() instanceof Sheep sheep)) return;
		if (AbstractSheep.getOwnerId(sheep) == null) return; // Not a sheep in flight
		if (event.getCause() == EntityDamageEvent.DamageCause.VOID) return;

		event.setCancelled(true);
	}

	/**
	 * Protects the owner from their own sheep, and reduces sheep damage for everyone else.
	 *
	 * @param event
	 */
	@EventHandler(ignoreCancelled = true)
	public void onPlayerDamagedBySheep(EntityDamageByEntityEvent event) {
		if (! (event.getEntity() instanceof Player player)) return;
		if (! (event.getDamager() instanceof Sheep sheep)) return;
		if (! isInGameWorld(player)) return;

		UUID ownerId = AbstractSheep.getOwnerId(sheep);
		if (ownerId != null && ownerId.equals(player.getUniqueId())) {
			player.setNoDamageTicks(0);
			event.setDamage(0);
			event.setCancelled(true);
			return;
		}

		// Reduce all other sheep damage to keep the game balanced.
		event.setDamage(event.getDamage() * SHEEP_DAMAGE_MULTIPLIER);
	}
}
