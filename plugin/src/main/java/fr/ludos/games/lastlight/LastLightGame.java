package fr.ludos.games.lastlight;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.World.Environment;
import org.bukkit.WorldCreator;
import org.bukkit.WorldType;
import org.bukkit.entity.Player;

import fr.ludos.core.Ludos;
import fr.ludos.core.PlayerList;
import fr.ludos.core.area.WorldBorderArea;
import fr.ludos.core.game.Game;
import fr.ludos.core.game.GameManager;
import fr.ludos.core.group.Group;
import fr.ludos.core.lobby.Lobby;
import fr.ludos.core.lobby.Lobby.ClearMode;
import fr.ludos.core.persistence.config.ConfigNodeCollection;
import fr.ludos.core.persistence.config.ConfigNodeMap;
import fr.ludos.core.world.WorldManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.NamedTextColor;
import xyz.xenondevs.invui.item.builder.AbstractItemBuilder;
import xyz.xenondevs.invui.item.builder.ItemBuilder;

/**
 * LastLightGame.
 */
public class LastLightGame extends Game {
	public static final String ID = "lastlight";

	private final Builder builder;

	public final Builder builder() {
		return this.builder;
	}

	private final WorldManager worldManager;

	@Override
	public WorldManager worldManager() {
		return worldManager;
	}

	private final LastLightTeamController teamController;

	@Override
	public LastLightTeamController teamController() {
		return teamController;
	}

	private final List<LastLightGeneratorController> generatorControllers;

	public List<LastLightGeneratorController> generatorController() {
		return generatorControllers;
	}

	private void spawnGenerators(World world) {
		List<Location> spawnPool = new ArrayList<>(List.of(
				new Location(world, 50, -60, 50),
				new Location(world, -50, -60, 50),
				new Location(world, 50, -60, -50),
				new Location(world, -50, -60, -50),
				new Location(world, 70, -60, 0),
				new Location(world, -70, -60, 0)));
		Collections.shuffle(spawnPool);

		for (int i = 0; i < generatorControllers.size(); i++) {
			generatorControllers.get(i).spawnGenerator(spawnPool.get(i));
		}
	}

	@Override
	protected void onGameSetup() {
		super.onGameSetup();
		generatorControllers.forEach(LastLightGeneratorController::start);
	}

	@Override
	protected void onGameStop() {
		generatorControllers.forEach(LastLightGeneratorController::stop);
		super.onGameStop();
	}

	protected LastLightGame(Builder builder, Group group) {
		super(builder, group, null);
		this.builder = builder;

		// À créer AVANT le worldManager : le lambda .config(...) l'utilise
		this.generatorControllers = List.of(
				new LastLightGeneratorController(this),
				new LastLightGeneratorController(this),
				new LastLightGeneratorController(this));

		this.worldManager = WorldManager.within(this)
				.of(builder.createWorldCreator())
				.withLobby(
						Lobby.within(this)
								.clear(ClearMode.ALL)
								.waitFor(new PlayerList.GroupWaitPlayers(group))
								.then(this::start))
				.inArea(
						WorldBorderArea.within(WorldBorderArea.CONFIG.getGameConfig(group, builder), plugin()))
				.config(this::spawnGenerators)
				.build();

		this.teamController = new LastLightTeamController(
				this,
				builder().getLudos().playersConfig.getGameConfig(group, builder));
	}

	/**
	 * LastLightGame.Builder.
	 */
	public static class Builder extends Game.Builder {

		public final ConfigNodeMap configMap = getConfigMap(List.of(
				getLudos().playersConfig,
				WorldBorderArea.CONFIG));

		public Builder(GameManager manager) {
			super(manager);
		}

		@Override
		public String getId() {
			return ID;
		}

		@Override
		public AbstractItemBuilder<?> createItem(Player player) {
			return new ItemBuilder(Material.SPRUCE_DOOR);
		}

		@Override
		public TextComponent displayName() {
			return Component.text("lastlight")
					.color(NamedTextColor.GOLD);
		}

		@Override
		public TextComponent getDescription() {
			return Component.text("Fight against hordes of Enemies with your friends.\n\n" +
					"Every few waves, you will have to defeat an especially ferocious enemy...");
		}

		public WorldCreator createWorldCreator() {
			String worldName = "lastlight_" + UUID.randomUUID();
			WorldCreator wc = new WorldCreator(worldName, new NamespacedKey(Ludos.NAMESPACE, worldName))
					.environment(Environment.NORMAL)
					.type(WorldType.FLAT)
					.generateStructures(true);
			return wc;
		}

		@Override
		public ConfigNodeCollection getConfig() {
			return configMap;
		}

		@Override
		public LastLightGame build(Group group) {
			return new LastLightGame(this, group);
		}
	}
}