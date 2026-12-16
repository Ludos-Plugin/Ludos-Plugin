package fr.ludos.games.lastlight;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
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
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import fr.ludos.core.game.GameProcessBase;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

/**
 * Générateur : un mini-jeu tiré au hasard (skill check, labyrinthe ou câbles)
 * à l'entrée, puis une jauge de chargement. Si le joueur quitte le menu, le
 * chargement s'arrête (la progression est conservée) et un nouveau mini-jeu
 * est lancé pour le prochain joueur.
 */
public class LastLightGeneratorController extends GameProcessBase {
	private static final int CHARGE_DURATION_TICKS = 20 * 60; // 60 s de chargement total
	private static final int REFRESH_PERIOD_TICKS = 5; // rafraîchissement de la jauge

	/**
	 * Etat du générateur.
	 */
	private enum Phase {
		IDLE, MINIGAME, CHARGING, DONE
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
	private int tickCounter;

	// Mini-jeux
	private GeneratorMinigame minigame;
	private GeneratorMinigame.Type currentType;
	private GeneratorMinigame.Type lastType; // gardé entre deux joueurs pour varier
	private GeneratorMinigame.Difficulty difficulty = GeneratorMinigame.Difficulty.HARD;

	public LastLightGeneratorController(LastLightGame game) {
		this.game = game;
	}

	/**
	 * Pose le générateur dans le monde de la partie et enregistre le listener.
	 *
	 * @param world le monde de la partie dans lequel poser le générateur
	 */
	/**
	 * Pose ce générateur à l'emplacement donné et enregistre son listener.
	 *
	 * @param spawn l'emplacement où poser le générateur
	 */
	public void spawnGenerator(Location spawn) {
		Block block = spawn.getBlock();
		block.setType(Material.AIR); // on vide la zone pour le générateur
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

	/**
	 * Change la difficulté des prochains mini-jeux (prévu pour le sabotage).
	 * Non appelée pour l'instant : le générateur reste en NORMAL.
	 *
	 * @param difficulty la nouvelle difficulté
	 */
	public void setDifficulty(GeneratorMinigame.Difficulty difficulty) {
		this.difficulty = difficulty;
	}

	// ------------------------------------------------------------------
	// Ouverture / fermeture
	// ------------------------------------------------------------------

	private void open(Player player) {
		release();

		holder = new GeneratorHolder();
		inventory = Bukkit.createInventory(holder, GeneratorGui.SIZE, Component.text("Générateur"));
		holder.setInventory(inventory);
		userId = player.getUniqueId();

		startMinigame(nextType()); // un mini-jeu est TOUJOURS relancé à l'arrivée d'un joueur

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
		minigame = null;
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
		if (phase == Phase.MINIGAME && minigame != null) {
			minigame.tick();
		} else if (phase == Phase.CHARGING) {
			tickCharging();
		}
	}

	// ------------------------------------------------------------------
	// Phase 1 : mini-jeu
	// ------------------------------------------------------------------

	// Tirage au hasard, sans jamais retomber deux fois de suite sur le même type
	private GeneratorMinigame.Type nextType() {
		List<GeneratorMinigame.Type> candidates = new ArrayList<>(List.of(GeneratorMinigame.Type.values()));
		candidates.remove(lastType);
		lastType = candidates.get(ThreadLocalRandom.current().nextInt(candidates.size()));
		return lastType;
	}

	private void startMinigame(GeneratorMinigame.Type type) {
		currentType = type;
		minigame = type.create(difficulty);
		phase = Phase.MINIGAME;

		GeneratorGui.fillBackground(inventory);
		minigame.start(inventory);
	}

	private void handleResult(Player player, GeneratorMinigame.Result result) {
		switch (result) {
			case SUCCESS -> {
				player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1.5f);
				startCharging();
			}
			case FAIL -> {
				player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
				startMinigame(currentType); // raté : même type, nouvelle disposition
			}
			default -> {
				// CONTINUE : rien à faire
			}
		}
	}

	// ------------------------------------------------------------------
	// Phase 2 : chargement
	// ------------------------------------------------------------------

	private void startCharging() {
		minigame = null;
		phase = Phase.CHARGING;
		tickCounter = 0;

		GeneratorGui.fillBackground(inventory);
		renderCharging();
	}

	private void tickCharging() {
		progress = Math.min(1.0, progress + 1.0 / CHARGE_DURATION_TICKS);

		if (++tickCounter % REFRESH_PERIOD_TICKS == 0) {
			renderCharging();
		}
		if (progress >= 1.0) {
			complete(generatorBlock);
		}
	}

	private void renderCharging() {
		int filled = (int) (progress * GeneratorGui.COLUMNS);
		for (int i = 0; i < GeneratorGui.COLUMNS; i++) {
			Material material = i < filled ? Material.LIME_STAINED_GLASS_PANE : Material.GRAY_STAINED_GLASS_PANE;
			inventory.setItem(GeneratorGui.slot(GeneratorGui.BAR_ROW, i), GeneratorGui.blank(material));
		}
		inventory.setItem(GeneratorGui.INFO_SLOT, GeneratorGui.named(Material.REDSTONE_LAMP,
				Component.text("Chargement : " + (int) (progress * 100) + " %", NamedTextColor.GREEN)));
	}

	private void complete(Block generatorBlock) {
		phase = Phase.DONE;

		Player user = user();
		if (user != null) {
			user.playSound(user.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
			user.closeInventory();
		}
		release();

		if (generatorBlock.getBlockData() instanceof org.bukkit.block.data.type.Furnace furnace) {
			furnace.setLit(true);
			generatorBlock.setBlockData(furnace);
		}

		Component message = Component.text("Le générateur est chargé !", NamedTextColor.GREEN);
		for (Player player : game.group().getOnlinePlayers()) {
			player.sendMessage(message);
		}
		// TODO : déclencher ici la suite du jeu (porte, vague, objectif...)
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

			if (phase != Phase.MINIGAME || minigame == null)
				return;
			if (!(event.getWhoClicked() instanceof Player player) || !player.getUniqueId().equals(userId))
				return;

			handleResult(player, minigame.click(player, event.getRawSlot()));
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
			release(); // le prochain joueur devra refaire un mini-jeu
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