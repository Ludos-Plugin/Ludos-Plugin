package fr.ludos.games.lastlight;

import java.util.concurrent.ThreadLocalRandom;

import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

/**
 * Skill check : arrêter un curseur mobile dans la zone verte.
 * NORMAL : 1 réussite. HARD : curseur plus rapide, zone d'un slot,
 * 3 réussites d'affilée.
 */
final class SkillCheckMinigame implements GeneratorMinigame {
    private static final int BAR_LENGTH = GeneratorGui.COLUMNS;

    private final int zoneSize;
    private final int cursorPeriodTicks;
    private final int hitsRequired;

    private Inventory inventory;
    private int cursor;
    private int direction;
    private int zoneStart;
    private int tickCounter;
    private int hits;

    SkillCheckMinigame(Difficulty difficulty) {
        boolean hard = difficulty == Difficulty.HARD;
        this.zoneSize = hard ? 1 : 2;
        this.cursorPeriodTicks = hard ? 2 : 3;
        this.hitsRequired = hard ? 3 : 1;
    }

    @Override
    public void start(Inventory inventory) {
        this.inventory = inventory;
        this.cursor = 0;
        this.direction = 1;
        this.tickCounter = 0;
        this.hits = 0;
        rollZone();
        render();
    }

    @Override
    public void tick() {
        if (++tickCounter % cursorPeriodTicks != 0) {
            return;
        }
        cursor += direction;
        if (cursor == 0 || cursor == BAR_LENGTH - 1) {
            direction = -direction; // aller-retour
        }
        render();
    }

    @Override
    public Result click(Player player, int rawSlot) {
        // n'importe quel clic (ou touche de swap) = "appui"
        if (!inZone(cursor)) {
            return Result.FAIL;
        }
        hits++;
        if (hits >= hitsRequired) {
            return Result.SUCCESS;
        }
        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1.5f);
        rollZone();
        render();
        return Result.CONTINUE;
    }

    private boolean inZone(int index) {
        return index >= zoneStart && index < zoneStart + zoneSize;
    }

    // Nouvelle zone, loin des bords et jamais sous le curseur
    private void rollZone() {
        do {
            zoneStart = ThreadLocalRandom.current().nextInt(1, BAR_LENGTH - zoneSize);
        } while (inZone(cursor));
    }

    private void render() {
        for (int i = 0; i < BAR_LENGTH; i++) {
            Material material;
            if (i == cursor) {
                material = Material.WHITE_STAINED_GLASS_PANE;
            } else if (inZone(i)) {
                material = Material.LIME_STAINED_GLASS_PANE;
            } else {
                material = Material.GRAY_STAINED_GLASS_PANE;
            }
            inventory.setItem(GeneratorGui.slot(GeneratorGui.BAR_ROW, i), GeneratorGui.blank(material));
        }

        String text = "Clique quand le curseur est dans la zone verte";
        if (hitsRequired > 1) {
            text += " (" + hits + "/" + hitsRequired + ")";
        }
        inventory.setItem(GeneratorGui.INFO_SLOT,
                GeneratorGui.named(Material.CLOCK, Component.text(text, NamedTextColor.YELLOW)));
    }
}