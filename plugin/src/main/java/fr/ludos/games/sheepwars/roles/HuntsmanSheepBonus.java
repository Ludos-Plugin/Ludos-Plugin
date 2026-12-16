package fr.ludos.games.sheepwars.roles;

import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Player;
import org.bukkit.entity.Sheep;
import org.bukkit.event.EventHandler;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.scoreboard.Team;

import fr.ludos.core.game.GameEvents;
import fr.ludos.games.sheepwars.SheepwarsGame;
import fr.ludos.games.sheepwars.items.AbstractSheep;
import fr.ludos.roles.huntsman.HuntsmanRole;

/**
 * Sheepwars bonus of the Huntsman: his arrows shoot enemy sheep down while they are in flight.
 * A sheep shot down is removed before landing, so its effect never triggers.
 */
public class HuntsmanSheepBonus extends GameEvents {
	public static final String ID = "sheepwars_huntsman_sheep_bonus";

	private final SheepwarsGame sheepwars;

	public HuntsmanSheepBonus(SheepwarsGame game) {
		super(game);
		this.sheepwars = game;
	}

	@EventHandler(ignoreCancelled = true)
	public void onArrowHitSheep(ProjectileHitEvent event) {
		if (! (event.getEntity() instanceof AbstractArrow arrow)) return;
		if (! (arrow.getShooter() instanceof Player shooter)) return;
		if (! (event.getHitEntity() instanceof Sheep sheep)) return;

		if (! sheepwars.group().isPlayer(shooter)) return;
		if (! sheepwars.ludos().roleManager().isPlayerRole(shooter, HuntsmanRole.ID)) return;

		// Only launched sheep carry an owner, landed ones are removed right away.
		UUID ownerId = AbstractSheep.getOwnerId(sheep);
		if (ownerId == null) return;

		OfflinePlayer owner = Bukkit.getOfflinePlayer(ownerId);
		if (! isEnemy(shooter, owner)) return;

		Location location = sheep.getLocation();
		location.getWorld().spawnParticle(Particle.CLOUD, location, 15, 0.3, 0.3, 0.3, 0.05);
		location.getWorld().playSound(location, Sound.ENTITY_SHEEP_DEATH, 1.0f, 1.2f);

		// The sheep timer stops by itself once the sheep is gone, without triggering the effect.
		sheep.remove();
		arrow.remove();
	}

	private boolean isEnemy(Player shooter, OfflinePlayer owner) {
		if (owner == null || owner.getUniqueId().equals(shooter.getUniqueId())) return false;

		Team shooterTeam = sheepwars.scoreboard().getEntryTeam(shooter.getName());
		Team ownerTeam = owner.getName() == null ? null : sheepwars.scoreboard().getEntryTeam(owner.getName());
		if (shooterTeam == null || ownerTeam == null) return true;

		return ! shooterTeam.equals(ownerTeam);
	}
}
