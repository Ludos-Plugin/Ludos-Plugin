package fr.ludos.games.sheepwars.items;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import org.bukkit.Color;
import org.bukkit.DyeColor;
import org.bukkit.Effect;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.entity.Sheep;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import fr.ludos.core.Ludos;
import fr.ludos.games.sheepwars.SheepDrop;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;

/**
 * Abstract base class for all sheep types in the Sheepwars game.
 * Provides common functionality and utility methods for sheep projectiles.
 */
public abstract class AbstractSheep implements Listener {

	private final String name;
	private final String description;
	private final Material material;

	private static final NamespacedKey SHEEP_OWNER =
		new NamespacedKey(JavaPlugin.getPlugin(Ludos.class), "sheep_owner");
	/** Marks the wool items given by the game, so plain wool does not launch sheep. */
	private static final NamespacedKey SHEEP_ITEM =
		new NamespacedKey(JavaPlugin.getPlugin(Ludos.class), "sheep_item");

	/** Default launch strength, used when the game does not set one. */
	public static final int DEFAULT_LAUNCH_STRENGTH = 4;

	/** Below this speed, a sheep is considered slow. */
	private static final double STUCK_SPEED = 0.1;
	/** How many ticks in a row a sheep must stay slow to be considered stuck. */
	private static final int STUCK_TICKS = 5;
	/** Maximum flight time before the effect triggers anyway (100 ticks = 5 seconds). */
	private static final int MAX_FLIGHT_TICKS = 100;
	/** Minimum horizontal speed for a sudden stop to count as an impact against a wall. */
	private static final double IMPACT_MIN_SPEED = 0.4;
	/** A sheep hits a wall when its horizontal speed drops below this fraction in one tick. */
	private static final double IMPACT_SPEED_RATIO = 0.25;
	/** A whistle is played every this many ticks while a sheep flies. */
	private static final int WHISTLE_PERIOD_TICKS = 4;

	/** Landing action of every sheep currently in flight, by sheep entity UUID. */
	private static final Map<UUID, Runnable> PENDING_LANDINGS = new HashMap<>();

	private int launchStrength = DEFAULT_LAUNCH_STRENGTH;

	/**
	 * Makes a sheep in flight land right now, where it is: its effect triggers immediately.
	 * @param sheep The sheep entity
	 * @return true if the sheep was in flight and has been triggered
	 */
	public static boolean triggerNow(Sheep sheep) {
		Runnable land = PENDING_LANDINGS.get(sheep.getUniqueId());
		if (land == null) return false;
		land.run();
		return true;
	}

	/**
	 * Constructs an AbstractSheep with the specified name, description, and material.
	 * @param name The name of the sheep item.
	 * @param description The description of the sheep item.
	 * @param material The material representing the sheep item.
	 */
	public AbstractSheep(String name, String description, Material material) {
		this.name = name;
		this.description = description;
		this.material = material;
	}

	/**
	 * Abstract method that each concrete sheep must implement.
	 * Defines the behavior when the sheep is launched by a player.
	 *
	 * @param launcher The player launching the sheep
	 * @param event The player interact event (nullable)
	 * @param item The wool item stack being used (nullable)
	 */
	public abstract void launch(Player launcher, @Nullable PlayerInteractEvent event, @Nullable ItemStack item);

	/**
	 * Gets the name of this sheep.
	 * @return The sheep name.
	 */
	public String getName() {
		return name;
	}

	/**
	 * Gets the description of this sheep.
	 * @return The sheep description.
	 */
	public String getDescription() {
		return description;
	}

	/**
	 * Gets the material representing this sheep.
	 * @return The wool material.
	 */
	public Material getMaterial() {
		return material;
	}

	/**
	 * Gets the launch strength used by sheep that do not set their own.
	 * @return The launch strength.
	 */
	public int getLaunchStrength() {
		return launchStrength;
	}

	/**
	 * Sets the launch strength used by sheep that do not set their own.
	 * @param launchStrength The new launch strength (at least 1).
	 */
	public void setLaunchStrength(int launchStrength) {
		this.launchStrength = Math.max(1, launchStrength);
	}

	/**
	 * Tags a sheep entity with its owner.
	 * @param sheep The sheep entity to tag
	 * @param owner The player who owns the sheep
	 */
	protected void tagOwner(Sheep sheep, Player owner) {
		sheep.getPersistentDataContainer().set(
			SHEEP_OWNER,
			PersistentDataType.STRING,
			owner.getUniqueId().toString()
		);
	}

	/**
	 * Gets the owner of a launched sheep.
	 * @param sheep The sheep entity
	 * @return The UUID of the player who launched it, or null if it is not a launched sheep
	 */
	public static @Nullable UUID getOwnerId(Sheep sheep) {
		String owner = sheep.getPersistentDataContainer().get(SHEEP_OWNER, PersistentDataType.STRING);
		if (owner == null) return null;
		try {
			return UUID.fromString(owner);
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	/**
	 * Removes the owner tag from a sheep entity.
	 * @param sheep The sheep entity to untag
	 */
	protected void untagOwner(Sheep sheep) {
		sheep.getPersistentDataContainer().remove(SHEEP_OWNER);
	}

	/**
	 * Consumes the wool item and cancels the event.
	 * Call this when a sheep is successfully launched.
	 *
	 * @param event The player interact event
	 * @param item The wool item stack
	 * @return Always returns true
	 */
	protected Boolean eventLaunchSheepWool(PlayerInteractEvent event, ItemStack item) {
		event.setCancelled(true);
		item.setAmount(item.getAmount() - 1);
		return true;
	}

	/**
	 * Spawns and launches a sheep with the specified color.
	 * Simple version that uses default values (no custom name, the game's launch strength).
	 *
	 * @param launcher The player launching the sheep
	 * @param event The player interact event (nullable)
	 * @param item The wool item stack (nullable)
	 * @param color The dye color for the sheep
	 * @return The spawned sheep entity
	 */
	protected Sheep spawnAndLaunchSheep(
			Player launcher,
			@Nullable PlayerInteractEvent event,
			@Nullable ItemStack item,
			DyeColor color) {
		return spawnAndLaunchSheep(launcher, event, item, color, null, launchStrength);
	}

	/**
	 * Template method that handles the common sheep spawning and launching logic.
	 * This is the complete version with full customization options for all sheep types.
	 *
	 * @param launcher The player launching the sheep
	 * @param event The player interact event (nullable)
	 * @param item The wool item stack (nullable)
	 * @param color The dye color for the sheep (nullable - if null, no color is set)
	 * @param customName The custom name for the sheep (nullable - e.g., "jeb_" for rainbow effect)
	 * @param velocityMultiplier The velocity multiplier for launching (typically 2 or 3)
	 * @return The spawned sheep entity
	 */
	protected Sheep spawnAndLaunchSheep(
		Player launcher,
		@Nullable PlayerInteractEvent event,
		@Nullable ItemStack item,
		@Nullable DyeColor color,
		@Nullable Component customName,
		int velocityMultiplier
	) {
		World world = launcher.getWorld();
		Location eye = launcher.getEyeLocation();
		Vector aim = eye.getDirection();

		// Consume the wool item
		if (event != null && item != null) {
			eventLaunchSheepWool(event, item);
		}

		// Spawn the sheep in front of the player's eyes, whatever the direction they face,
		// centered on the line of sight (a sheep's location is its feet, it is ~1.3 blocks tall).
		Location spawnLocation = eye.clone().add(aim.clone().multiply(1.0)).subtract(0, 0.65, 0);
		Sheep sheep = (Sheep) world.spawnEntity(spawnLocation, EntityType.SHEEP);

		// Configure sheep appearance
		sheep.setCustomNameVisible(true);
		sheep.setAdult();

		// Show which sheep is coming, colored by rarity, so players can react
		// (a custom name, like "jeb_" for the rainbow Nuke, takes precedence).
		sheep.customName(customName != null
			? customName
			: Component.text(name, SheepDrop.getRarityColor(material)).decoration(TextDecoration.BOLD, true));

		if (color != null) {
			sheep.setColor(color);
		}

		// Launch the sheep with configurable velocity
		Vector direction = aim.clone().multiply(velocityMultiplier);
		sheep.setVelocity(direction);

		return sheep;
	}

	/**
	 * Starts a timer for a sheep projectile that triggers an effect on landing.
	 *
	 * @param sheep The sheep entity
	 * @param effectAction The effect to trigger when the sheep lands (Runnable)
	 * @param owner The player who launched the sheep
	 */
	protected void startSheepTimer(Sheep sheep, Runnable effectAction, Player owner) {
		tagOwner(sheep, owner);

		final UUID sheepId = sheep.getUniqueId();
		// Landing: runs the effect once, whether the sheep lands by itself or is triggered early.
		final Runnable land = () -> {
			if (PENDING_LANDINGS.remove(sheepId) == null) return;
			effectAction.run();  // Execute the custom effect

			untagOwner(sheep);
			sheep.remove();
		};
		PENDING_LANDINGS.put(sheepId, land);

		new BukkitRunnable() {
			int flightTime = 0;
			int slowTicks = 0;
			double previousHorizontalSpeed = -1;

			@Override
			public void run() {
				if (sheep == null || sheep.isDead() || ! PENDING_LANDINGS.containsKey(sheepId)) {
					// Removed (shot down...) or already triggered early
					PENDING_LANDINGS.remove(sheepId);
					this.cancel();
					return;
				}

				// A sheep is only slow for one or two ticks at the top of its arc,
				// so it must stay slow for a while to count as stuck (against a wall, a mast...).
				if (sheep.getVelocity().length() < STUCK_SPEED) {
					slowTicks++;
				} else {
					slowTicks = 0;
				}
				boolean stuck = slowTicks >= STUCK_TICKS;

				// Hitting a wall (sail, mast, hull) stops the sheep horizontally all at once,
				// while air drag alone only slows it down a little each tick.
				Vector velocity = sheep.getVelocity();
				double horizontalSpeed = Math.hypot(velocity.getX(), velocity.getZ());
				boolean hitWall = previousHorizontalSpeed >= IMPACT_MIN_SPEED
					&& horizontalSpeed < previousHorizontalSpeed * IMPACT_SPEED_RATIO;
				previousHorizontalSpeed = horizontalSpeed;

				if (sheep.isOnGround() || stuck || hitWall || flightTime >= MAX_FLIGHT_TICKS) {
					land.run();
					this.cancel();
					return;
				}

				sheep.getLocation().getWorld().playEffect(sheep.getLocation(), Effect.SMOKE, 0);

				// Whistle while flying, higher and higher, to warn the players it is coming
				if (flightTime % WHISTLE_PERIOD_TICKS == 0) {
					float pitch = (float) Math.min(2.0, 0.8 + flightTime * 0.04);
					sheep.getWorld().playSound(sheep.getLocation(), Sound.BLOCK_NOTE_BLOCK_FLUTE, 1.0f, pitch);
				}
				flightTime++;
			}
		}.runTaskTimer(JavaPlugin.getPlugin(Ludos.class), 0L, 1L);
	}

	/**
	 * Creates an ItemStack representing the sheep item.
	 * @param amount The quantity of the item stack.
	 * @return The created ItemStack.
	 */
	public ItemStack createSheepItem(int amount) {
		ItemStack item = new ItemStack(material, amount);
		ItemMeta meta = item.getItemMeta();

		meta.displayName(Component.text(name, NamedTextColor.BLUE)
			.decoration(TextDecoration.BOLD, true));
		meta.lore(List.of(Component.text(description, NamedTextColor.AQUA)));
		meta.getPersistentDataContainer().set(SHEEP_ITEM, PersistentDataType.BYTE, (byte) 1);

		item.setItemMeta(meta);
		return item;
	}

	/**
	 * Checks whether an item is a sheep wool given by the game (and not plain wool).
	 * @param item The item to check
	 * @return true if it is a sheep item
	 */
	public static boolean isSheepItem(@Nullable ItemStack item) {
		if (item == null || ! item.hasItemMeta()) return false;
		return item.getItemMeta().getPersistentDataContainer().has(SHEEP_ITEM, PersistentDataType.BYTE);
	}

	/**
	 * Transforms blocks in a sphere from one material to another.
	 *
	 * @param center The center location of the sphere
	 * @param radius The radius of the sphere
	 * @param materialToReplace The material that should be replaced (e.g., AIR)
	 * @param materialToSet The material to set blocks to
	 * @param sound The sound to play after transformation
	 */
	protected void transformToAnotherMaterial(Location center, int radius, Material materialToReplace,
		Material materialToSet, Sound sound) {

		for (int x = -radius; x <= radius; x++) {
			for (int y = -radius; y <= radius; y++) {
				for (int z = -radius; z <= radius; z++) {

					if (Math.sqrt(x*x + y*y + z*z) <= radius) {
						Block block = center.clone().add(x, y, z).getBlock();

						if (block.getType() != materialToReplace)
							block.setType(materialToSet);
					}
				}
			}
		}
		center.getWorld().playSound(center, sound, 1.0f, 1.0f);
	}

	/**
	 * Creates a potion effect cloud at the specified location.
	 *
	 * @param loc The location to spawn the cloud
	 * @param effectType The potion effect type
	 * @param particle The particle effect
	 * @param color The color of the cloud
	 * @param amplifier The strength of the given effectType
	 */
	protected void createPotionEffectCloud(Location loc, PotionEffectType effectType, Particle particle, Color color, int amplifier) {
		AreaEffectCloud cloud = (AreaEffectCloud) loc.getWorld().spawnEntity(loc, EntityType.AREA_EFFECT_CLOUD);

		cloud.setRadius(4.0f);
		cloud.setDuration(160); // Duration of presence (in ticks, 160 = 8 seconds)
		cloud.setWaitTime(0); // Apply effect immediately

		PotionEffect effect = new PotionEffect(effectType, 60, amplifier);
		cloud.addCustomEffect(effect, true);

		cloud.setParticle(particle);
		cloud.setColor(color);

		loc.getWorld().playSound(loc, Sound.ENTITY_SPLASH_POTION_BREAK, 1.0f, 0.5f);
	}

	// Event handlers shared by all sheep (drops, damage) are in SheepEntityListener:
	// here, they would run once per sheep type registered.
}
