package fr.ludos.games.lastlight;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

/**
 * Labyrinthe : atteindre le bloc d'or en cliquant sur une case libre alignée
 * avec le joueur (le déplacement s'arrête sur la case cliquée).
 * NORMAL : labyrinthe visible en entier. HARD : brouillard (seules les cases
 * proches du joueur sont visibles) et chemin solution plus long.
 */
final class MazeMinigame implements GeneratorMinigame {
    private static final int ROWS = GeneratorGui.GAME_ROWS; // 5 (impair)
    private static final int COLS = GeneratorGui.COLUMNS; // 9 (impair)
    private static final int[][] STEPS = { { -1, 0 }, { 1, 0 }, { 0, -1 }, { 0, 1 } };
    private static final int FOG_RADIUS = 2;
    private static final int MAX_ATTEMPTS = 50;

    private final boolean fog;
    private final int minSolutionLength;
    private final boolean[][] open = new boolean[ROWS][COLS];

    private Inventory inventory;
    private int playerRow;
    private int playerCol;

    MazeMinigame(Difficulty difficulty) {
        boolean hard = difficulty == Difficulty.HARD;
        this.fog = hard;
        this.minSolutionLength = hard ? 20 : 16;
    }

    @Override
    public void start(Inventory inventory) {
        this.inventory = inventory;
        this.playerRow = 0;
        this.playerCol = 0;

        int attempts = 0;
        do {
            carve();
            attempts++;
        } while (solutionLength() < minSolutionLength && attempts < MAX_ATTEMPTS);

        render();
    }

    @Override
    public void tick() {
        // rien : le labyrinthe ne bouge pas
    }

    @Override
    public Result click(Player player, int rawSlot) {
        if (rawSlot < 0 || rawSlot >= GeneratorGui.SIZE) {
            return Result.CONTINUE;
        }
        int row = rawSlot / COLS - GeneratorGui.FIRST_ROW;
        int col = rawSlot % COLS;
        if (row < 0 || row >= ROWS || !open[row][col]) {
            return Result.CONTINUE;
        }
        // même case, ou case non alignée avec le joueur
        if ((row == playerRow) == (col == playerCol)) {
            return Result.CONTINUE;
        }

        // le trajet en ligne droite doit être entièrement libre
        int dr = Integer.signum(row - playerRow);
        int dc = Integer.signum(col - playerCol);
        int r = playerRow;
        int c = playerCol;
        while (r != row || c != col) {
            r += dr;
            c += dc;
            if (!open[r][c]) {
                return Result.CONTINUE;
            }
        }

        playerRow = row;
        playerCol = col;
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.2f);
        render();

        return playerRow == ROWS - 1 && playerCol == COLS - 1 ? Result.SUCCESS : Result.CONTINUE;
    }

    private boolean inBounds(int row, int col) {
        return row >= 0 && row < ROWS && col >= 0 && col < COLS;
    }

    // Génère un labyrinthe parfait (parcours en profondeur) sur les cases paires
    private void carve() {
        for (boolean[] line : open) {
            Arrays.fill(line, false);
        }

        Deque<int[]> stack = new ArrayDeque<>();
        open[0][0] = true;
        stack.push(new int[] { 0, 0 });

        while (!stack.isEmpty()) {
            int[] current = stack.peek();

            List<int[]> options = new ArrayList<>();
            for (int[] step : STEPS) {
                int row = current[0] + step[0] * 2;
                int col = current[1] + step[1] * 2;
                if (inBounds(row, col) && !open[row][col]) {
                    options.add(new int[] { row, col });
                }
            }
            if (options.isEmpty()) {
                stack.pop();
                continue;
            }

            int[] next = options.get(ThreadLocalRandom.current().nextInt(options.size()));
            open[(current[0] + next[0]) / 2][(current[1] + next[1]) / 2] = true; // abat le mur entre les deux
            open[next[0]][next[1]] = true;
            stack.push(next);
        }
    }

    // Longueur (en cases) du chemin entre le départ et l'arrivée
    private int solutionLength() {
        int[][] dist = new int[ROWS][COLS];
        for (int[] line : dist) {
            Arrays.fill(line, -1);
        }

        Deque<int[]> queue = new ArrayDeque<>();
        dist[0][0] = 0;
        queue.add(new int[] { 0, 0 });

        while (!queue.isEmpty()) {
            int[] current = queue.poll();
            for (int[] step : STEPS) {
                int row = current[0] + step[0];
                int col = current[1] + step[1];
                if (inBounds(row, col) && open[row][col] && dist[row][col] < 0) {
                    dist[row][col] = dist[current[0]][current[1]] + 1;
                    queue.add(new int[] { row, col });
                }
            }
        }
        return dist[ROWS - 1][COLS - 1];
    }

    private void render() {
        for (int r = 0; r < ROWS; r++) {
            for (int c = 0; c < COLS; c++) {
                Material material;
                boolean hidden = fog
                        && Math.max(Math.abs(r - playerRow), Math.abs(c - playerCol)) > FOG_RADIUS;
                if (r == playerRow && c == playerCol) {
                    material = Material.LIME_CONCRETE;
                } else if (hidden) {
                    material = Material.BLACK_STAINED_GLASS_PANE;
                } else if (r == ROWS - 1 && c == COLS - 1) {
                    material = Material.GOLD_BLOCK;
                } else if (open[r][c]) {
                    material = Material.WHITE_STAINED_GLASS_PANE;
                } else {
                    material = Material.GRAY_STAINED_GLASS_PANE;
                }
                inventory.setItem(GeneratorGui.slot(GeneratorGui.FIRST_ROW + r, c), GeneratorGui.blank(material));
            }
        }

        inventory.setItem(GeneratorGui.INFO_SLOT, GeneratorGui.named(Material.COMPASS,
                Component.text("Rejoins le bloc d'or : clique sur une case libre alignée avec toi",
                        NamedTextColor.YELLOW)));
    }
}