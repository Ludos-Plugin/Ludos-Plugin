package fr.ludos.roles.assassin.items.trap;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Trident;
import org.bukkit.event.EventHandler;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerPickupArrowEvent;
import org.bukkit.event.player.PlayerTeleportEvent.TeleportCause;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitTask;

import fr.ludos.core.Utility;
import fr.ludos.core.game.Game;
import fr.ludos.core.game.teamController.GameTeamController;
import fr.ludos.core.item.ItemSlot;
import fr.ludos.core.item.SpecialItem;
import fr.ludos.roles.assassin.AssassinRole;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;

/**
 * An Assassin's teleport beacon: throw the trident, it plants itself where it lands, then use it to return there.
 */
public class AssassinTeleport extends SpecialItem<AssassinTeleport> {
	public static final String ID = "marker_teleportation";
	private static final Material MATERIAL = Material.TRIDENT;

	AssassinTeleport(SpecialItem.ItemData info, Events events) {
		super(info, events);
	}

	@Override
	public TextComponent displayName() {
		return Component.text("Marker Teleportation");
	}

	@Override
	public List<Component> getLore() {
		Events events = (Events) getEvents();
		int maxDistance = events.getMaxDistance();

		return List.of(
			Component.text("Throw it to place a marker").decoration(TextDecoration.ITALIC, false),
			Component.text("Right click to come back to it !").decoration(TextDecoration.ITALIC, false),
			Component.text("Max distance : " + (maxDistance > 0 ? maxDistance + " blocks" : "unlimited")).decoration(TextDecoration.ITALIC, false),
			Component.text("Cooldown : " + events.getCooldownSeconds() + " secondes").decoration(TextDecoration.ITALIC, false)
		);
	}

	/**
	 * Events for the {@link AssassinTeleport}.
	 */
	public static class Events extends SpecialItem.Events<AssassinTeleport> {
		private static final int DISPLAY_PERIOD = 5;
		// Part de la portée restante sous laquelle la barre passe en jaune, pour prévenir l'Assassin
		private static final float WARNING_RATIO = 0.2f;

		/**
		 * A thrown Marker trident.
		 * While it flies, {@code location} and {@code support} are null. Once planted, {@code location} is the spot
		 * the Assassin comes back to, and {@code support} the block the trident is stuck in.
		 * @param tridentId The ID of the trident
		 * @param location Location of the beacon trident
		 * @param support The block location of a block into which the trident was planted
		 */
		private record Beacon(UUID tridentId, Location location, Location support) {
			boolean isPlanted() {
				return location != null;
			}
		}

		private final AssassinRole role;
		private final Map<UUID, Beacon> beacons = new HashMap<>();
		private final Map<UUID, BossBar> distanceBars = new HashMap<>();
		private final Set<UUID> alertedPlayers = new HashSet<>();
		private BukkitTask displayTask = null;

		public Events(Game game, AssassinRole role) {
			super(game, new Events.Info(ItemSlot.HOTBAR_3));
			this.role = role;
		}

		@Override
		public String getTypeId() {
			return ID;
		}

		@Override
		public boolean isWeapon() {
			return false;
		}

		public int getCooldownSeconds() {
			return role.config(role.getBuilder().teleportCooldown);
		}

		/**
		 * @return The maximum distance, in blocks, from which the Assassin can return to their beacon (0 = unlimited)
		 */
		public int getMaxDistance() {
			return role.config(role.getBuilder().markerMaxDistance);
		}

		/**
		 * @return The distance, in blocks, under which an enemy is considered near the beacon (0 = disabled)
		 */
		public int getDetectionRadius() {
			return role.config(role.getBuilder().markerDetectionRadius);
		}

		@Override
		protected void onItemStart() {
			super.onItemStart();

			displayTask = Bukkit.getScheduler().runTaskTimer(game.plugin(), this::displayDistances, 0L, DISPLAY_PERIOD);
		}

		/**
		 * Shows each Assassin with a planted beacon how far they are from it, and whether enemies are near it, in a boss bar.
		 * The action bar is not used, as some games (Manhunt) overwrite it every tick.
		 */
		private void displayDistances() {
			Iterator<Map.Entry<UUID, Beacon>> iterator = beacons.entrySet().iterator();
			while (iterator.hasNext()) {
				Map.Entry<UUID, Beacon> entry = iterator.next();
				UUID playerId = entry.getKey();
				Beacon beacon = entry.getValue();

				if (! beacon.isPlanted()) {
					// Un trident perdu en vol (tombé dans le vide…) libère le Marker pour un nouveau lancer
					Entity trident = Bukkit.getEntity(beacon.tridentId());
					if (trident == null || !trident.isValid()) {
						iterator.remove();
						hideDistanceBar(playerId);
					}
					continue;
				}

				Player player = Bukkit.getPlayer(playerId);
				if (player == null) continue;

				Location beaconLocation = beacon.location();
				int enemiesNear = countEnemiesNear(player, beaconLocation);
				alertIfEnemyArrived(player, enemiesNear > 0);

				BossBar bar = distanceBars.computeIfAbsent(playerId, k ->
					BossBar.bossBar(Component.empty(), 1f, BossBar.Color.GREEN, BossBar.Overlay.NOTCHED_10)
				);
				updateDistanceBar(bar, player, beaconLocation, enemiesNear);
				player.showBossBar(bar);
			}
		}

		private int countEnemiesNear(Player assassin, Location beaconLocation) {
			int radius = getDetectionRadius();
			if (radius <= 0) return 0;

			GameTeamController teamController = game.teamController();
			Location center = beaconLocation.clone().add(0.5, 0, 0.5);

			return (int) center.getNearbyPlayers(radius).stream()
				.filter(Utility.IS_ENTITY_ALIVE)
				.filter(other -> !other.equals(assassin))
				.filter(other -> teamController == null || !teamController.arePlayersAllies(other, assassin))
				// getNearbyPlayers cherche dans un cube : on garde seulement ceux dans le rayon
				.filter(other -> other.getLocation().distanceSquared(center) <= (double) radius * radius)
				.count();
		}

		private void alertIfEnemyArrived(Player assassin, boolean enemyNear) {
			if (!enemyNear) {
				alertedPlayers.remove(assassin.getUniqueId());
				return;
			}

			// Le son ne joue qu'à l'arrivée d'un ennemi, pas en boucle tant qu'il reste près de la balise
			if (alertedPlayers.add(assassin.getUniqueId())) {
				assassin.playSound(assassin.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 1f, 1.5f);
			}
		}

		private void updateDistanceBar(BossBar bar, Player player, Location beaconLocation, int enemiesNear) {
			Component title = distanceMessage(player, beaconLocation);
			if (enemiesNear > 0) {
				title = title.append(Component.text(
					"  ⚠ " + enemiesNear + (enemiesNear > 1 ? " enemies" : " enemy") + " near the marker",
					NamedTextColor.LIGHT_PURPLE
				));
			}
			bar.name(title);

			float progress;
			BossBar.Color color;
			int maxDistance = getMaxDistance();
			if (!player.getWorld().equals(beaconLocation.getWorld())) {
				progress = 0f;
				color = BossBar.Color.RED;
			} else if (maxDistance <= 0) {
				progress = 1f;
				color = BossBar.Color.GREEN;
			} else {
				// La barre se vide à mesure que l'Assassin s'éloigne : pleine sur la balise, vide à la distance max
				long distance = distanceTo(player, beaconLocation);
				progress = Math.max(0f, 1f - (float) distance / maxDistance);

				if (distance > maxDistance) {
					color = BossBar.Color.RED;
				} else if (progress <= WARNING_RATIO) {
					color = BossBar.Color.YELLOW;
				} else {
					color = BossBar.Color.GREEN;
				}
			}

			// Un ennemi près de la balise passe avant la distance : c'est l'information la plus urgente
			if (enemiesNear > 0) {
				color = BossBar.Color.PURPLE;
			}
			bar.progress(progress).color(color);
		}

		private void hideDistanceBar(UUID playerId) {
			BossBar bar = distanceBars.remove(playerId);
			if (bar == null) return;

			Player player = Bukkit.getPlayer(playerId);
			if (player != null) player.hideBossBar(bar);
		}

		private Component distanceMessage(Player player, Location beaconLocation) {
			if (!player.getWorld().equals(beaconLocation.getWorld())) {
				return Component.text("Marker is in another world", NamedTextColor.RED);
			}

			long distance = distanceTo(player, beaconLocation);
			int maxDistance = getMaxDistance();
			if (maxDistance <= 0) {
				return Component.text("Marker : " + distance + " blocks", NamedTextColor.GREEN);
			}
			if (distance > maxDistance) {
				return Component.text("Marker too far : " + distance + " / " + maxDistance + " blocks", NamedTextColor.RED);
			}
			return Component.text("Marker : " + distance + " / " + maxDistance + " blocks", NamedTextColor.GREEN);
		}

		private boolean isInRange(Player player, Location beaconLocation) {
			if (!player.getWorld().equals(beaconLocation.getWorld())) return false;

			int maxDistance = getMaxDistance();
			return maxDistance <= 0 || distanceTo(player, beaconLocation) <= maxDistance;
		}

		/**
		 * @return The distance between the Player and the center of the beacon, rounded to the block
		 * @param player The Player from which to measure the distance to the beacon
		 * @param beaconLocation The Beacon location from which to measure the distance to the Player
		 */
		private static long distanceTo(Player player, Location beaconLocation) {
			return Math.round(player.getLocation().distance(beaconLocation.clone().add(0.5, 0.5, 0.5)));
		}

		private Map.Entry<UUID, Beacon> findBeacon(Entity trident) {
			UUID tridentId = trident.getUniqueId();
			for (Map.Entry<UUID, Beacon> entry : beacons.entrySet()) {
				if (entry.getValue().tridentId().equals(tridentId)) return entry;
			}
			return null;
		}

		@EventHandler
		public void onMarkerUse(PlayerInteractEvent event) {
			if (event.getHand() != EquipmentSlot.HAND || !event.getAction().isRightClick()) return;

			Player player = event.getPlayer();
			if (!isPlayerValid(player)) return;
			if (getItem(player.getInventory().getItemInMainHand()) == null) return;

			Beacon beacon = beacons.get(player.getUniqueId());
			boolean onCooldown = player.getCooldown(MATERIAL) > 0;

			// Sans balise, le clic droit arme le lancer du trident, comme en vanilla
			if (beacon == null && !onCooldown) return;

			// Avec une balise, le clic droit téléporte au lieu de lancer un second trident
			event.setCancelled(true);
			if (beacon == null) return;

			if (!beacon.isPlanted()) {
				player.sendActionBar(Component.text("The marker is still flying"));
				return;
			}
			teleportToBeacon(player, beacon);
		}

		private void teleportToBeacon(Player player, Beacon beacon) {
			Location beaconLocation = beacon.location();
			if (!isInRange(player, beaconLocation)) {
				player.sendActionBar(distanceMessage(player, beaconLocation));
				return;
			}

			Location destination = beaconLocation.clone().add(0.5, 0, 0.5);
			if (!destination.getBlock().isPassable() || !destination.clone().add(0, 1, 0).getBlock().isPassable()) {
				player.sendActionBar(Component.text("Destination of Marker is blocked"));
				return;
			}

			// On garde la direction du regard du joueur
			destination.setYaw(player.getLocation().getYaw());
			destination.setPitch(player.getLocation().getPitch());
			if (!player.teleport(destination, TeleportCause.PLUGIN)) return;

			removeBeacon(player.getUniqueId());
			player.setCooldown(MATERIAL, 20 * getCooldownSeconds());
			player.playSound(player.getLocation(), Sound.ITEM_TRIDENT_RETURN, 1f, 1f);
			player.sendActionBar(Component.text("Teleportation succesful"));
		}

		@EventHandler(ignoreCancelled = true)
		public void onMarkerThrow(ProjectileLaunchEvent event) {
			if (!(event.getEntity() instanceof Trident trident)) return;
			if (!(trident.getShooter() instanceof Player player)) return;
			if (!isPlayerValid(player)) return;
			if (getItem(trident.getItem()) == null) return;

			UUID playerId = player.getUniqueId();
			if (beacons.containsKey(playerId)) {
				// Une seule balise à la fois (normalement impossible : le clic droit téléporte dès qu'une balise existe)
				event.setCancelled(true);
				return;
			}

			// Un trident planté disparaît au bout d'une minute, sauf s'il a Loyalty et peut être ramassé.
			// Il ne revient vers son lanceur qu'après avoir touché une entité, ce qui n'arrive pas (onMarkerHit),
			// et personne ne peut le ramasser (onMarkerPickup)
			trident.setLoyaltyLevel(1);
			trident.setPickupStatus(AbstractArrow.PickupStatus.ALLOWED);
			beacons.put(playerId, new Beacon(trident.getUniqueId(), null, null));

			// Le lancer retire le trident de l'inventaire juste après cet event :
			// on en redonne un au tick suivant, qui servira à se téléporter
			Bukkit.getScheduler().runTask(game.plugin(), () -> refreshPlayerInventory(player));
		}

		@EventHandler(ignoreCancelled = true)
		public void onMarkerHit(ProjectileHitEvent event) {
			if (!(event.getEntity() instanceof Trident trident)) return;

			Map.Entry<UUID, Beacon> entry = findBeacon(trident);
			if (entry == null) return;

			if (event.getHitEntity() != null) {
				// Le trident traverse les entités sans les blesser, et va se planter plus loin
				event.setCancelled(true);
				return;
			}

			Block hitBlock = event.getHitBlock();
			BlockFace hitFace = event.getHitBlockFace();
			if (hitBlock == null || hitFace == null || entry.getValue().isPlanted()) return;

			// La balise est le bloc d'air contre la face touchée : c'est là que l'Assassin reviendra
			Location location = hitBlock.getRelative(hitFace).getLocation();
			entry.setValue(new Beacon(trident.getUniqueId(), location, hitBlock.getLocation()));

			Player player = Bukkit.getPlayer(entry.getKey());
			if (player != null) {
				player.sendActionBar(Component.text("Marker Ready. Right Click to Teleport"));
			}
		}

		@EventHandler(ignoreCancelled = true)
		public void onMarkerPickup(PlayerPickupArrowEvent event) {
			if (findBeacon(event.getArrow()) != null) {
				event.setCancelled(true);
			}
		}

		@EventHandler(ignoreCancelled = true)
		public void onMarkerSupportBreak(BlockBreakEvent event) {
			Location brokenLocation = event.getBlock().getLocation();
			for (Beacon beacon : beacons.values()) {
				// Casser le bloc dans lequel le trident est planté le ferait tomber
				if (beacon.isPlanted() && beacon.support().equals(brokenLocation)) {
					event.setCancelled(true);
					return;
				}
			}
		}

		private void removeBeacon(UUID playerId) {
			Beacon beacon = beacons.remove(playerId);
			if (beacon != null) {
				removeTrident(beacon);
			}
			hideDistanceBar(playerId);
			alertedPlayers.remove(playerId);
		}

		private static void removeTrident(Beacon beacon) {
			Entity trident = Bukkit.getEntity(beacon.tridentId());
			if (trident != null) {
				trident.remove();
			}
		}

		@Override
		protected void onItemStop() {
			super.onItemStop();

			if (displayTask != null) {
				displayTask.cancel();
				displayTask = null;
			}

			beacons.values().forEach(Events::removeTrident);
			beacons.clear();

			distanceBars.forEach((playerId, bar) -> {
				Player player = Bukkit.getPlayer(playerId);
				if (player != null) player.hideBossBar(bar);
			});
			distanceBars.clear();
			alertedPlayers.clear();
		}

		@Override
		protected AssassinTeleport getItemInternal(SpecialItem.ItemData info) {
			return new AssassinTeleport(info, this);
		}

		@Override
		protected AssassinTeleport createItemInternal(Player owner) {
			ItemStack stack = new ItemStack(MATERIAL);
			ItemMeta meta = stack.getItemMeta();
			// Un trident fait 9 dégâts en main : on le ramène aux dégâts à mains nues
			meta.addAttributeModifier(Attribute.GENERIC_ATTACK_DAMAGE, new AttributeModifier(
				UUID.randomUUID(), "marker_no_damage", 0, AttributeModifier.Operation.ADD_NUMBER, EquipmentSlot.HAND
			));
			meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
			stack.setItemMeta(meta);

			return new AssassinTeleport(new SpecialItem.ItemData(stack, owner), this);
		}

		@Override
		protected Boolean isPlayerValidInternal(OfflinePlayer owner) {
			return game.ludos().roleManager().isPlayerRole(owner, AssassinRole.ID);
		}
	}
}
