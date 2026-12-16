package fr.ludos.games.lastlight;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;

/**
 * Câbles : cliquer sur une borne de gauche puis sur la borne de droite de la
 * même couleur. NORMAL : 4 câbles, une erreur désélectionne simplement.
 * HARD : 5 câbles, une erreur réinitialise tout (nouvelle disposition).
 */
final class WiresMinigame implements GeneratorMinigame {
    private static final int COLS = GeneratorGui.COLUMNS;
    private static final int RIGHT_COL = COLS - 1;
    private static final int FIRST_CHANNEL = 2; // colonne du trajet vertical du 1er câble

    /**
     * Couleur d'un câble.
     *
     * @param terminal le matériau de la borne
     * @param wire     le matériau du câble dessiné
     * @param color    la couleur du texte
     * @param name     le nom affiché de la couleur
     */
    private record WireColor(Material terminal, Material wire, NamedTextColor color, String name) {
    }

    private static final List<WireColor> COLORS = List.of(
            new WireColor(Material.RED_CONCRETE, Material.RED_STAINED_GLASS_PANE, NamedTextColor.RED, "Rouge"),
            new WireColor(Material.BLUE_CONCRETE, Material.BLUE_STAINED_GLASS_PANE, NamedTextColor.BLUE, "Bleu"),
            new WireColor(Material.YELLOW_CONCRETE, Material.YELLOW_STAINED_GLASS_PANE, NamedTextColor.YELLOW,
                    "Jaune"),
            new WireColor(Material.LIME_CONCRETE, Material.LIME_STAINED_GLASS_PANE, NamedTextColor.GREEN, "Vert"),
            new WireColor(Material.PURPLE_CONCRETE, Material.PURPLE_STAINED_GLASS_PANE, NamedTextColor.DARK_PURPLE,
                    "Violet"));

    private final int count;
    private final boolean strict;

    private Inventory inventory;
    private WireColor[] left;
    private WireColor[] right;
    private boolean[] leftConnected;
    private boolean[] rightConnected;
    private int[] target; // pour chaque borne gauche, l'index de la borne droite reliée
    private int selected;
    private int connections;

    WiresMinigame(Difficulty difficulty) {
        boolean hard = difficulty == Difficulty.HARD;
        this.count = hard ? 5 : 4;
        this.strict = hard;
    }

    @Override
    public void start(Inventory inventory) {
        this.inventory = inventory;
        this.leftConnected = new boolean[count];
        this.rightConnected = new boolean[count];
        this.target = new int[count];
        this.selected = -1;
        this.connections = 0;

        List<WireColor> pool = new ArrayList<>(COLORS);
        Collections.shuffle(pool);
        List<WireColor> chosen = new ArrayList<>(pool.subList(0, count));
        this.left = chosen.toArray(new WireColor[0]);

        // la colonne de droite doit être dans un ordre différent de celle de gauche
        do {
            Collections.shuffle(chosen);
            this.right = chosen.toArray(new WireColor[0]);
        } while (Arrays.equals(left, right));

        render();
    }

    @Override
    public void tick() {
        // rien : les câbles ne bougent pas
    }

    @Override
    public Result click(Player player, int rawSlot) {
        if (rawSlot < 0 || rawSlot >= GeneratorGui.SIZE) {
            return Result.CONTINUE;
        }
        int index = rawSlot / COLS - GeneratorGui.FIRST_ROW;
        int col = rawSlot % COLS;
        if (index < 0 || index >= count) {
            return Result.CONTINUE;
        }

        if (col == 0) {
            if (!leftConnected[index]) {
                selected = index;
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.2f);
                render();
            }
            return Result.CONTINUE;
        }

        if (col == RIGHT_COL && selected >= 0 && !rightConnected[index]) {
            if (right[index].equals(left[selected])) {
                leftConnected[selected] = true;
                rightConnected[index] = true;
                target[selected] = index;
                selected = -1;
                connections++;
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1f, 1.5f);
                render();
                return connections == count ? Result.SUCCESS : Result.CONTINUE;
            }

            // mauvaise borne
            selected = -1;
            if (strict) {
                return Result.FAIL; // le controller relance avec une nouvelle disposition
            }
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
            render();
        }
        return Result.CONTINUE;
    }

    // Pose un item sur une case de la zone de jeu (ligne 0 = première ligne de jeu)
    private void set(int gameRow, int col, ItemStack item) {
        inventory.setItem(GeneratorGui.slot(GeneratorGui.FIRST_ROW + gameRow, col), item);
    }

    private ItemStack terminal(WireColor wire, boolean connected, boolean isSelected) {
        String text = (isSelected ? "▶ " : "") + wire.name() + (connected ? " ✔" : "");
        Component name = Component.text(text, wire.color());
        if (isSelected) {
            name = name.decorate(TextDecoration.BOLD);
        }
        return GeneratorGui.named(wire.terminal(), name);
    }

    private void render() {
        ItemStack filler = GeneratorGui.blank(Material.BLACK_STAINED_GLASS_PANE);
        for (int r = 0; r < GeneratorGui.GAME_ROWS; r++) {
            for (int c = 0; c < COLS; c++) {
                set(r, c, filler);
            }
        }

        // trajets des câbles déjà reliés : horizontal, vertical (colonne propre),
        // horizontal
        for (int i = 0; i < count; i++) {
            if (!leftConnected[i]) {
                continue;
            }
            int j = target[i];
            int channel = FIRST_CHANNEL + i;
            ItemStack wire = GeneratorGui.blank(left[i].wire());
            for (int c = 1; c <= channel; c++) {
                set(i, c, wire);
            }
            for (int r = Math.min(i, j); r <= Math.max(i, j); r++) {
                set(r, channel, wire);
            }
            for (int c = channel; c < RIGHT_COL; c++) {
                set(j, c, wire);
            }
        }

        // bornes par-dessus les câbles
        for (int i = 0; i < count; i++) {
            set(i, 0, terminal(left[i], leftConnected[i], selected == i));
            set(i, RIGHT_COL, terminal(right[i], rightConnected[i], false));
        }

        String hint = "Relie chaque câble à la borne de même couleur (" + connections + "/" + count + ")";
        if (strict) {
            hint += " - une erreur réinitialise tout";
        }
        inventory.setItem(GeneratorGui.INFO_SLOT,
                GeneratorGui.named(Material.REDSTONE, Component.text(hint, NamedTextColor.YELLOW)));
    }
}