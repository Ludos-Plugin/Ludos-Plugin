package fr.ludos.roles.assassin.items;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import fr.ludos.core.game.Game;
import fr.ludos.core.item.ItemSlot;
import fr.ludos.core.item.SpecialItem;
import fr.ludos.roles.assassin.AssassinRole;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;

/**
 * Implementation of the Assassin Boots, for use by any Player with
 * {@link AssassinRole}.
 */
public class AssassinBoots extends SpecialItem<AssassinBoots> {
	public static final String ID = "assassin_boots";

	AssassinBoots(SpecialItem.ItemData info, Events events) {
		super(info, events);
	}

	@Override
	public TextComponent displayName() {
		return Component.text("Bottes d'Assassin");
	}

	@Override
	public List<Component> getLore() {
		return new ArrayList<>(Arrays.asList(
				Component.text("Vitesse augmentée"),
				Component.text("Saut amélioré"),
				Component.text("Résistance aux dégâts de chute (+2 blocs)")));
	}

	/**
	 * Events for the {@link AssassinBoots}.
	 */
	public static class Events extends SpecialItem.Events<AssassinBoots> {
		private static final int EFFECT_REFRESH_PERIOD = 20;
		private static final int EFFECT_DURATION = 20 * 2;
		// Jump Boost I protège déjà d'un bloc de chute en vanilla, ce qui fait +2 blocs
		// au total
		private static final double FALL_DAMAGE_REDUCTION = 1.0;

		private BukkitTask effectTask = null;

		public Events(Game game) {
			super(game, new Events.Info(ItemSlot.BOOTS));
		}

		@Override
		public String getTypeId() {
			return ID;
		}

		@Override
		public boolean isWeapon() {
			return false;
		}

		@Override
		protected void onItemStart() {
			super.onItemStart();

			effectTask = new BukkitRunnable() {
				@Override
				public void run() {
					for (Player player : game.ludos().roleManager().getPlayersOfRole(AssassinRole.ID)) {
						if (!isPlayerValid(player))
							continue;
						if (getItem(player.getInventory().getBoots()) == null)
							continue;

						player.addPotionEffect(
								new PotionEffect(PotionEffectType.SPEED, EFFECT_DURATION, 1, true, false));
						player.addPotionEffect(
								new PotionEffect(PotionEffectType.JUMP, EFFECT_DURATION, 0, true, false));
					}
				}
			}.runTaskTimer(game.plugin(), 0, EFFECT_REFRESH_PERIOD);
		}

		@Override
		protected void onItemStop() {
			super.onItemStop();

			if (effectTask != null) {
				effectTask.cancel();
				effectTask = null;
			}
		}

		@EventHandler
		public void onFallDamage(EntityDamageEvent event) {
			if (!(event.getEntity() instanceof Player player))
				return;
			if (!isPlayerValid(player))
				return;

			if (event.getCause() != EntityDamageEvent.DamageCause.FALL)
				return;

			ItemStack bootsStack = player.getInventory().getBoots();
			if (getItem(bootsStack) == null)
				return;

			double damage = event.getDamage() - FALL_DAMAGE_REDUCTION;
			if (damage <= 0) {
				event.setCancelled(true);
			} else {
				event.setDamage(damage);
			}
		}

		@Override
		protected AssassinBoots getItemInternal(SpecialItem.ItemData info) {
			return new AssassinBoots(info, this);
		}

		@Override
		protected AssassinBoots createItemInternal(Player owner) {
			return new AssassinBoots(new SpecialItem.ItemData(new ItemStack(Material.IRON_BOOTS), owner), this);
		}

		@Override
		protected Boolean isPlayerValidInternal(OfflinePlayer owner) {
			return game.ludos().roleManager().isPlayerRole(owner, AssassinRole.ID);
		}
	}
}
