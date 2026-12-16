package fr.ludos.roles.rampart;

import java.util.LinkedHashMap;
import java.util.List;

import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import fr.ludos.core.Ludos;
import fr.ludos.core.game.Game;
import fr.ludos.core.game.GameEvents;
import fr.ludos.core.role.Role;
import fr.ludos.roles.rampart.items.RampartDash;
import fr.ludos.roles.rampart.items.RampartHelm;
import fr.ludos.roles.rampart.items.RampartShield;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.NamedTextColor;
import xyz.xenondevs.invui.item.builder.AbstractItemBuilder;
import xyz.xenondevs.invui.item.builder.ItemBuilder;

/**
 * Implementation of the Rampart {@link Role}.
 */
public class RampartRole extends Role {
	public static final String ID = "rampart";

	public RampartRole(Builder builder, Game game) {
		super(builder, game);
	}

	@Override
	protected LinkedHashMap<String, GameEvents> createGameEvents(Role.Builder builder, Game game) {
		return new LinkedHashMap<>() {{
			put(RampartShield.ID, new RampartShield.Events(game));
			put(RampartHelm.ID, new RampartHelm.Events(game));
			put(RampartDash.ID, new RampartDash.Events(game));
		}};
	}

	@Override
	protected void onRoleStart() {
		super.onRoleStart();

		List<Player> players = game().group().getOnlinePlayers().stream()
			.filter(getBuilder().getManager().ofRole(ID))
			.toList();

		PotionEffect absorbEffect = new PotionEffect(
			PotionEffectType.ABSORPTION,
			Integer.MAX_VALUE,
			0,
			false,
			false
		);

		for (Player player : players) {
			player.getAttribute(Attribute.GENERIC_MAX_HEALTH).setBaseValue(28.0);
			player.addPotionEffect(absorbEffect);
		}
	}

	@Override
	protected void onRoleStop() {
		super.onRoleStop();

		List<Player> players = game().group().getOnlinePlayers().stream()
			.filter(getBuilder().getManager().ofRole(ID))
			.toList();

		for (Player player : players) {
			player.getAttribute(Attribute.GENERIC_MAX_HEALTH).setBaseValue(20.0);
			player.removePotionEffect(PotionEffectType.ABSORPTION);
		}
	}

	@EventHandler
	public void onPlayerHit(EntityDamageByEntityEvent event) {
		if (! (event.getDamager() instanceof Player attacker)) return;

		if (! getBuilder().getManager().getPlayersOfRole(ID).contains(attacker)) return;

		Material material = attacker.getInventory().getItemInMainHand().getType();

		double multiplier = switch (material) {
			case WOODEN_SWORD -> 0.9;
			case IRON_SWORD -> 0.7;
			case STONE_SWORD -> 0.8;
			case DIAMOND_SWORD -> 0.6;
			default -> 1;
		};

		event.setDamage(event.getDamage() * multiplier);
	}

	/**
	 * Builder for the {@link RampartRole}.
	 */
	public static class Builder extends Role.Builder {
		@Override
		public String getId() {
			return ID;
		}

		public Builder(Ludos ludos) {
			super(ludos.roleManager(), ludos);
		}

		@Override
		public Role build(Game game) {
			return new RampartRole(this, game);
		}

		@Override
		public AbstractItemBuilder<?> createItem(Player player) {
			return new ItemBuilder(Material.SHIELD);
		}

		@Override
		public TextComponent displayName() {
			return Component.text("Rampart")
				.color(NamedTextColor.GOLD);
		}

		@Override
		public String getIcon() {
			return "🛡"; // Shield
		}

		@Override
		public TextComponent getDescription() {
			return Component.text("Guard against threats of all kinds, as the Rampart.\n" +
				"With his shield in hand, the Rampart protects himself and his allies against any and all attacks."
			);
		}
	}
}