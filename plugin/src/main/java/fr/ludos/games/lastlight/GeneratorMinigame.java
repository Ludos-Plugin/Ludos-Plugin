package fr.ludos.games.lastlight;

import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;

/**
 * Mini-jeu affiché dans le menu du générateur.
 */
public interface GeneratorMinigame {

    /**
     * Résultat d'une action du joueur.
     */
    enum Result {
        CONTINUE, SUCCESS, FAIL
    }

    /**
     * Difficulté d'un mini-jeu. HARD est prévue pour le sabotage.
     */
    enum Difficulty {
        NORMAL, HARD
    }

    /**
     * Types de mini-jeux disponibles.
     */
    enum Type {
        SKILL_CHECK, MAZE, WIRES;

        GeneratorMinigame create(Difficulty difficulty) {
            return switch (this) {
                case SKILL_CHECK -> new SkillCheckMinigame(difficulty);
                case MAZE -> new MazeMinigame(difficulty);
                case WIRES -> new WiresMinigame(difficulty);
            };
        }
    }

    /**
     * Démarre le mini-jeu et dessine son état initial.
     *
     * @param inventory l'inventaire du menu (le décor est déjà posé)
     */
    void start(Inventory inventory);

    /**
     * Appelé à chaque tick tant que le mini-jeu est actif.
     */
    void tick();

    /**
     * Appelé quand le joueur clique dans le menu.
     *
     * @param player  le joueur qui clique
     * @param rawSlot le slot cliqué (négatif si hors de la fenêtre)
     * @return CONTINUE si le mini-jeu continue, SUCCESS s'il est réussi, FAIL s'il
     *         est raté (il sera alors relancé avec une nouvelle disposition)
     */
    Result click(Player player, int rawSlot);
}