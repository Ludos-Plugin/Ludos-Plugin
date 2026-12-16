package fr.ludos.games.lastlight;

import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import fr.ludos.core.game.GameProcessBase;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;

/**
 * Générateur : un skill check à l'entrée, puis une jauge de chargement.
 * Si le joueur quitte le menu, le chargement s'arrête (la progression est
 * conservée) et le skill check est relancé pour le prochain joueur.
 */
public class LastLightGeneratorController extends GameProcessBase {
	private static final int INVENTORY_SIZE = 27;
	private static final int BAR_OFFSET = 9; // 2e ligne de l'inventaire
	private static final int BAR_LENGTH = 9;
	private static final int INFO_SLOT = 4;

	private static final int ZONE_SIZE = 2; // largeur de la zone cible (en slots)
	private static final int CURSOR_PERIOD_TICKS = 3; // le curseur avance tous les 3 ticks
	private static final int CHARGE_DURATION_TICKS = 20 * 60; // 60 s de chargement total
	private static final int REFRESH_PERIOD_TICKS = 5; // rafraîchissement de la jauge

	/**
	 * Etat du générateur.
	 */
	private enum Phase {
		IDLE, SKILL_CHECK, CHARGING, DONE
	}

	private final LastLightGame game;

	private Block generatorBlock;
	private GeneratorListener listener;

	private Phase phase = Phase.IDLE;
	private double progress; // 0.0 -> 1.0, conservé entre deux joueurs

	private UUID userId;
	private GeneratorHolder holder;
	private Inventory inventory;
	private BukkitTask task;

	// Skill check
	private int cursor;
	private int direction;
	private int zoneStart;
	private int tickCounter;

	public LastLightGeneratorController(LastLightGame game) {
		this.game = game;
	}

	/**
	 * Pose le générateur dans le monde de la partie et enregistre le listener.
	 *
	 * @param world le monde de la partie dans lequel poser le générateur
	 */
	public void spawnGenerator(World world) {
		Block block = new Location(world, 0, -60, 0).getBlock();
		block.setType(Material.BLAST_FURNACE);

		this.generatorBlock = block;
		this.phase = Phase.IDLE;
		this.progress = 0;

		if (listener == null) {
			listener = new GeneratorListener();
			Bukkit.getPluginManager().registerEvents(listener, plugin());
		}
	}

	/**
	 * Indique si le générateur est entièrement chargé.
	 *
	 * @return true si le chargement est terminé
	 */
	public boolean isCharged() {
		return phase == Phase.DONE;
	}

	// ------------------------------------------------------------------
	// Ouverture / fermeture
	// ------------------------------------------------------------------

	private void open(Player player) {
		release();

		holder = new GeneratorHolder();
		inventory = Bukkit.createInventory(holder, INVENTORY_SIZE, Component.text("Générateur"));
		holder.setInventory(inventory);
		userId = player.getUniqueId();

		fillBackground();
		startSkillCheck(); // le skill check est TOUJOURS relancé à l'arrivée d'un joueur

		player.openInventory(inventory);
		task = Bukkit.getScheduler().runTaskTimer(plugin(), this::tick, 1L, 1L);
	}

	// Libère le générateur pour le prochain joueur (la progression est gardée)
	private void release() {
		if (task != null) {
			task.cancel();
			task = null;
		}
		if (phase != Phase.DONE) {
			phase = Phase.IDLE;
		}
		userId = null;
		holder = null;
		inventory = null;
	}

	private Player user() {
		return userId == null ? null : Bukkit.getPlayer(userId);
	}

	private boolean isOurs(Inventory inv) {
		return holder != null && inv.getHolder() == holder;
	}

	// ------------------------------------------------------------------
	// Boucle principale (1 tick)
	// ------------------------------------------------------------------

	private void tick() {
		if (user() == null) {
			release(); // joueur déconnecté
			return;
		}
		if (phase == Phase.SKILL_CHECK) {
			tickSkillCheck();
		} else if (phase == Phase.CHARGING) {
			tickCharging();
		}
	}

	// ------------------------------------------------------------------
	// Phase 1 : skill check
	// ------------------------------------------------------------------

	private void startSkillCheck() {
		phase = Phase.SKILL_CHECK;
		cursor = 0;
		direction = 1;
		tickCounter = 0;
		// zone loin des bords (slots 1 à 6 pour une zone de 2)
		zoneStart = ThreadLocalRandom.current().nextInt(1, BAR_LENGTH - ZONE_SIZE);

		inventory.setItem(INFO_SLOT, named(Material.CLOCK,
				Component.text("Clique quand le curseur est dans la zone verte", NamedTextColor.YELLOW)));
		renderSkillCheck();
	}

	private void tickSkillCheck() {
		if (++tickCounter % CURSOR_PERIOD_TICKS != 0) {
			return;
		}
		cursor += direction;
		if (cursor == 0 || cursor == BAR_LENGTH - 1) {
			direction = -direction; // aller-retour
		}
		renderSkillCheck();
	}

	private void renderSkillCheck() {
		for (int i = 0; i < BAR_LENGTH; i++) {
			Material material;
			if (i == cursor) {
				material = Material.WHITE_STAINED_GLASS_PANE;
			} else if (i >= zoneStart && i < zoneStart + ZONE_SIZE) {
				material = Material.LIME_STAINED_GLASS_PANE;
			} else {
				material = Material.GRAY_STAINED_GLASS_PANE;
			}
			inventory.setItem(BAR_OFFSET + i, named(material, Component.text(" ")));
		}
	}

	private void onSkillCheckInput(Player player) {
		boolean success = cursor >= zoneStart && cursor < zoneStart + ZONE_SIZE;
		if (success) {
			player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1.5f);
			phase = Phase.CHARGING;
			tickCounter = 0;
			renderCharging();
		} else {
			player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
			startSkillCheck(); // raté : nouvelle zone
		}
	}

	// ------------------------------------------------------------------
	// Phase 2 : chargement
	// ------------------------------------------------------------------

	private void tickCharging() {
		progress = Math.min(1.0, progress + 1.0 / CHARGE_DURATION_TICKS);

		if (++tickCounter % REFRESH_PERIOD_TICKS == 0) {
			renderCharging();
		}
		if (progress >= 1.0) {
			complete();
		}
	}

	private void renderCharging() {
		int filled = (int) (progress * BAR_LENGTH);
		for (int i = 0; i < BAR_LENGTH; i++) {
			Material material = i < filled ? Material.LIME_STAINED_GLASS_PANE : Material.GRAY_STAINED_GLASS_PANE;
			inventory.setItem(BAR_OFFSET + i, named(material, Component.text(" ")));
		}
		inventory.setItem(INFO_SLOT, named(Material.REDSTONE_LAMP,
				Component.text("Chargement : " + (int) (progress * 100) + " %", NamedTextColor.GREEN)));
	}

	private void complete() {
		phase = Phase.DONE;

		Player user = user();
		if (user != null) {
			user.playSound(user.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
			user.closeInventory();
		}
		release();

		Component message = Component.text("Le générateur est chargé !", NamedTextColor.GREEN);
		for (Player player : game.group().getOnlinePlayers()) {
			player.sendMessage(message);
		}
		// TODO : déclencher ici la suite du jeu (porte, vague, objectif...)
	}

	// ------------------------------------------------------------------
	// Utilitaires d'affichage
	// ------------------------------------------------------------------

	private void fillBackground() {
		ItemStack filler = named(Material.BLACK_STAINED_GLASS_PANE, Component.text(" "));
		for (int slot = 0; slot < INVENTORY_SIZE; slot++) {
			boolean inBar = slot >= BAR_OFFSET && slot < BAR_OFFSET + BAR_LENGTH;
			if (!inBar && slot != INFO_SLOT) {
				inventory.setItem(slot, filler);
			}
		}
	}

	private ItemStack named(Material material, Component name) {
		ItemStack item = new ItemStack(material);
		ItemMeta meta = item.getItemMeta();
		meta.displayName(name.decoration(TextDecoration.ITALIC, false));
		item.setItemMeta(meta);
		return item;
	}

	// ------------------------------------------------------------------
	// Listener
	// ------------------------------------------------------------------

	/**
	 * Listener du menu générateur.
	 */
	public class GeneratorListener implements Listener {

		@EventHandler
		public void onInteract(PlayerInteractEvent event) {
			if (event.getAction() != Action.RIGHT_CLICK_BLOCK)
				return;
			if (event.getHand() != EquipmentSlot.HAND)
				return; // évite le double déclenchement
			if (event.getPlayer().isSneaking())
				return; // permet de poser des blocs dessus

			Block block = event.getClickedBlock();
			if (block == null || generatorBlock == null || !block.equals(generatorBlock))
				return;

			event.setCancelled(true); // annule le GUI vanilla du four

			Player player = event.getPlayer();
			if (phase == Phase.DONE) {
				player.sendMessage(Component.text("Le générateur est déjà chargé.", NamedTextColor.GRAY));
				return;
			}
			if (userId != null && !userId.equals(player.getUniqueId())) {
				player.sendMessage(Component.text("Quelqu'un utilise déjà le générateur.", NamedTextColor.RED));
				return;
			}
			open(player);
		}

		@EventHandler
		public void onClick(InventoryClickEvent event) {
			if (!isOurs(event.getInventory()))
				return;

			event.setCancelled(true); // aucun objet ne peut être déplacé

			if (phase != Phase.SKILL_CHECK)
				return;
			if (!(event.getWhoClicked() instanceof Player player) || !player.getUniqueId().equals(userId))
				return;

			// n'importe quel clic (ou touche de swap) = "appui" du skill check
			onSkillCheckInput(player);
		}

		@EventHandler
		public void onDrag(InventoryDragEvent event) {
			if (isOurs(event.getInventory())) {
				event.setCancelled(true);
			}
		}

		@EventHandler
		public void onClose(InventoryCloseEvent event) {
			if (!isOurs(event.getInventory()))
				return;

			if (phase == Phase.CHARGING && event.getPlayer() instanceof Player player) {
				player.sendMessage(Component.text(
						"Chargement interrompu à " + (int) (progress * 100) + " %.", NamedTextColor.RED));
			}
			release(); // le prochain joueur devra refaire le skill check
		}

		@EventHandler
		public void onQuit(PlayerQuitEvent event) {
			if (event.getPlayer().getUniqueId().equals(userId)) {
				release();
			}
		}
	}

	/**
	 * Lie l'inventaire du menu à ce générateur.
	 */
	public class GeneratorHolder implements InventoryHolder {
		private Inventory holderInventory;

		public void setInventory(Inventory inventory) {
			this.holderInventory = inventory;
		}

		@Override
		public Inventory getInventory() {
			return holderInventory;
		}
	}

	@Override
	protected JavaPlugin plugin() {
		return game.plugin();
	}

	@Override
	protected void onStop() {
		super.onStop();
		release();
		if (listener != null) {
			HandlerList.unregisterAll(listener);
			listener = null;
		}
		generatorBlock = null;
	}
}