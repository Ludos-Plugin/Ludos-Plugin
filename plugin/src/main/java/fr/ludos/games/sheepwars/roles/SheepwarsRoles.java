package fr.ludos.games.sheepwars.roles;

import java.util.LinkedHashMap;

import fr.ludos.core.game.GameEvents;
import fr.ludos.games.sheepwars.SheepwarsGame;
import fr.ludos.roles.assassin.AssassinRole;
import fr.ludos.roles.assassin.items.TeleportScroll;
import fr.ludos.roles.harvester.HarvesterRole;
import fr.ludos.roles.huntsman.HuntsmanRole;
import fr.ludos.roles.rampart.RampartRole;
import fr.ludos.roles.rampart.items.RampartDash;

/**
 * Sheepwars-specific adjustments of the plugin's {@link fr.ludos.core.role.Role}s.
 * <p>
 * Each Role keeps its normal kit, minus what breaks the game, plus one Sheepwars bonus.
 * Everything is done here, through {@link fr.ludos.core.game.Game#digestRoleEvents}, so the Roles themselves are left untouched.
 */
public final class SheepwarsRoles {

	private SheepwarsRoles() { }

	public static LinkedHashMap<String, GameEvents> digest(SheepwarsGame game, String roleId, LinkedHashMap<String, GameEvents> events) {
		if (roleId == null) return events;

		switch (roleId.toLowerCase()) {
			case AssassinRole.ID -> {
				// The Teleport Scroll would let the Assassin walk onto the enemy ship.
				events.remove(TeleportScroll.ID);
			}
			case HuntsmanRole.ID -> {
				events.put(HuntsmanSheepBonus.ID, new HuntsmanSheepBonus(game));
			}
			case RampartRole.ID -> {
				// The Charge would throw the Rampart off his ship, into the void.
				events.remove(RampartDash.ID);
				events.put(RampartSheepBonus.ID, new RampartSheepBonus(game));
			}
			case HarvesterRole.ID -> {
				events.put(HarvesterRepairBonus.ID, new HarvesterRepairBonus(game));
			}
			default -> { }
		}

		return events;
	}
}
