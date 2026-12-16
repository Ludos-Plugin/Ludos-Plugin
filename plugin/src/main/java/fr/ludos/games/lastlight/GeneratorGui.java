package fr.ludos.games.lastlight;

import org.bukkit.Material;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;

/**
 * Constantes et utilitaires d'affichage du menu du générateur.
 * Le menu fait 54 slots : la ligne 0 contient l'info (slot 4),
 * les lignes 1 à 5 forment la zone de jeu.
 */
final class GeneratorGui {
    static final int SIZE = 54;
    static final int COLUMNS = 9;
    static final int INFO_SLOT = 4;
    static final int FIRST_ROW = 1; // première ligne de la zone de jeu
    static final int GAME_ROWS = 5; // nombre de lignes de la zone de jeu
    static final int BAR_ROW = 3; // ligne de la barre (skill check / chargement)

    private GeneratorGui() {
    }

    /**
     * Calcule le numéro de slot d'une case.
     *
     * @param row ligne de l'inventaire (0 à 5)
     * @param col colonne (0 à 8)
     * @return le numéro de slot
     */
    static int slot(int row, int col) {
        return row * COLUMNS + col;
    }

    /**
     * Crée un item avec un nom, sans italique.
     *
     * @param material le type d'item
     * @param name     le nom affiché
     * @return l'item créé
     */
    static ItemStack named(Material material, Component name) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(name.decoration(TextDecoration.ITALIC, false));
        item.setItemMeta(meta);
        return item;
    }

    /**
     * Crée un item dont le nom est vide (pas d'infobulle utile).
     *
     * @param material le type d'item
     * @return l'item créé
     */
    static ItemStack blank(Material material) {
        return named(material, Component.text(" "));
    }

    /**
     * Remplit tout l'inventaire (sauf le slot d'info) de vitres noires.
     *
     * @param inventory l'inventaire à remplir
     */
    static void fillBackground(Inventory inventory) {
        ItemStack filler = blank(Material.BLACK_STAINED_GLASS_PANE);
        for (int slot = 0; slot < SIZE; slot++) {
            if (slot != INFO_SLOT) {
                inventory.setItem(slot, filler);
            }
        }
    }
}