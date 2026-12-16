package fr.ludos.core.role;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scoreboard.Team;
import org.jetbrains.annotations.Nullable;

import fr.ludos.core.Ludos;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

/**
 * Displays the icon of each player's {@link Role} before their name in the tab list.
 */
public final class RoleTabList implements Listener {
	private static final long REFRESH_PERIOD_TICKS = 20;

	private final Ludos ludos;
	private final Map<UUID, Component> displayed = new HashMap<>();

	public RoleTabList(Ludos ludos) {
		this.ludos = ludos;
	}

	public void start() {
		ludos.getServer().getScheduler().runTaskTimer(ludos, this::refreshAll, 1, REFRESH_PERIOD_TICKS);
	}

	private void refreshAll() {
		for (Player player : ludos.getServer().getOnlinePlayers()) {
			refresh(player);
		}
	}

	void refresh(Player player) {
		Role.Builder role = ludos.roleManager().getPlayerRole(player);
		Component name = role == null ? null : buildName(role, player);

		Component previous = name == null
			? displayed.remove(player.getUniqueId())
			: displayed.put(player.getUniqueId(), name);
		if (name == null ? previous == null : name.equals(previous)) return;
		player.playerListName(name);
	}

	private static Component buildName(Role.Builder role, Player player) {
		Team team = player.getScoreboard().getEntryTeam(player.getName());
		return buildName(role, player.getName(), team);
	}

	static Component buildName(Role.Builder role, String playerName, @Nullable Team team) {
		return Component.text()
			.append(Component.text(role.getIcon() + " ").color(role.displayName().color()))
			.append(Component.text(playerName).color(
				team != null && team.hasColor() ? team.color() : NamedTextColor.WHITE
			))
			.build();
	}

	@EventHandler
	public void onPlayerQuit(PlayerQuitEvent event) {
		displayed.remove(event.getPlayer().getUniqueId());
	}
}
