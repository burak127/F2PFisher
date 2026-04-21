import org.dreambot.api.methods.Calculations;
import org.dreambot.api.methods.container.impl.Inventory;
import org.dreambot.api.methods.container.impl.bank.Bank;
import org.dreambot.api.methods.depositbox.DepositBox;
import org.dreambot.api.methods.input.Camera;
import org.dreambot.api.input.Mouse;
import org.dreambot.api.methods.interactive.NPCs;
import org.dreambot.api.methods.interactive.Players;
import org.dreambot.api.methods.map.Area;
import org.dreambot.api.methods.map.Tile;
import org.dreambot.api.methods.skills.Skill;
import org.dreambot.api.methods.skills.Skills;
import org.dreambot.api.methods.tabs.Tab;
import org.dreambot.api.methods.tabs.Tabs;
import org.dreambot.api.methods.walking.impl.Walking;
import org.dreambot.api.script.AbstractScript;
import org.dreambot.api.script.Category;
import org.dreambot.api.script.ScriptManifest;
import org.dreambot.api.utilities.Sleep;
import org.dreambot.api.methods.interactive.GameObjects;
import org.dreambot.api.wrappers.interactive.GameObject;
import org.dreambot.api.wrappers.interactive.NPC;
import org.dreambot.api.wrappers.items.Item;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseEvent;
import java.awt.event.MouseListener;

@ScriptManifest(
        name = "F2P Fisher",
        description = "F2P fishing script - Shrimps, Trout/Salmon, Lobsters and more",
        author = "Burak127",
        version = 1.0,
        category = Category.FISHING
)
public class F2PFisher extends AbstractScript implements MouseListener {

    // ========== CONFIGURATION (set by GUI) ==========
    private FishingLocation selectedLocation = null;
    private boolean powerFish = false; // true = drop fish, false = bank fish

    // Karamja deposit box
    private static final int DEPOSIT_BOX_ID = 50902;
    private static final Tile DEPOSIT_BOX_TILE = new Tile(3029, 3210, 0);

    // ========== AREAS ==========
    private enum FishingLocation {
        LUMBRIDGE_SWAMP_SHRIMP(
                "Lumbridge Swamp - Shrimp/Anchovies",
                new Area(3237, 3148, 3247, 3158),
                "Net", "Small fishing net",
                1, "Raw shrimps", "Raw anchovies"
        ),
        DRAYNOR_SHRIMP(
                "Draynor Village - Shrimp/Anchovies",
                new Area(3083, 3225, 3089, 3233),
                "Net", "Small fishing net",
                1, "Raw shrimps", "Raw anchovies"
        ),
        BARBARIAN_VILLAGE_TROUT(
                "Barbarian Village - Trout/Salmon",
                new Area(3103, 3422, 3111, 3436),
                "Lure", "Fly fishing rod",
                20, "Raw trout", "Raw salmon"
        ),
        KARAMJA_LOBSTER(
                "Karamja - Lobsters",
                new Area(2920, 3174, 2928, 3181),
                "Cage", "Lobster pot",
                40, "Raw lobster"
        ),
        KARAMJA_SWORDFISH(
                "Karamja - Swordfish/Tuna",
                new Area(2920, 3174, 2928, 3181),
                "Harpoon", "Harpoon",
                35, "Raw swordfish", "Raw tuna"
        );

        final String displayName;
        final Area fishingArea;
        final String action;
        final String toolName;
        final int levelReq;
        final String[] fishNames;

        FishingLocation(String displayName, Area fishingArea,
                        String action, String toolName, int levelReq, String... fishNames) {
            this.displayName = displayName;
            this.fishingArea = fishingArea;
            this.action = action;
            this.toolName = toolName;
            this.levelReq = levelReq;
            this.fishNames = fishNames;
        }

        @Override
        public String toString() {
            return displayName;
        }
    }

    // ========== STATE ==========
    private enum State {
        FISHING, BANKING, WALKING_TO_FISH, WALKING_TO_BANK, DROPPING, EQUIPPING, DEPOSITING
    }

    // ========== TRACKING ==========
    private boolean gearReady = false;
    private boolean initialized = false;
    private long startTime;
    private int startXP;
    private int startLevel;
    private int fishCaught = 0;
    private int lastXP = 0;
    private String currentStatus = "Starting...";

    // ========== ANTIBAN ==========
    private long lastAntibanAction = 0;
    private long nextAntibanDelay = Calculations.random(20000, 60000);
    private int actionsSinceLastPause = 0;

    // ========== PAINT ==========
    private boolean paintVisible = true;
    private final Rectangle toggleButton = new Rectangle(478, 344, 38, 18);

    // ========== GUI ==========
    private boolean guiComplete = false;

    @Override
    public void onStart() {
        log("F2P Fisher starting...");
        showGUI();
    }

    private void showGUI() {
        SwingUtilities.invokeLater(() -> {
            JFrame frame = new JFrame("F2P Fisher Setup");
            frame.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
            frame.setSize(360, 260);
            frame.setLocationRelativeTo(null);
            frame.setResizable(false);
            frame.setAlwaysOnTop(true);

            JPanel panel = new JPanel();
            panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
            panel.setBorder(BorderFactory.createEmptyBorder(15, 20, 15, 20));
            panel.setBackground(new Color(30, 30, 40));

            // Title
            JLabel title = new JLabel("F2P Fisher");
            title.setFont(new Font("Segoe UI", Font.BOLD, 18));
            title.setForeground(new Color(100, 200, 255));
            title.setAlignmentX(Component.CENTER_ALIGNMENT);
            panel.add(title);
            panel.add(Box.createVerticalStrut(15));

            // Location selector
            JLabel locLabel = new JLabel("Fishing Location:");
            locLabel.setForeground(Color.WHITE);
            locLabel.setFont(new Font("Segoe UI", Font.PLAIN, 12));
            locLabel.setAlignmentX(Component.CENTER_ALIGNMENT);
            panel.add(locLabel);
            panel.add(Box.createVerticalStrut(5));

            JComboBox<FishingLocation> locationBox = new JComboBox<>(FishingLocation.values());
            locationBox.setMaximumSize(new Dimension(300, 30));
            locationBox.setFont(new Font("Segoe UI", Font.PLAIN, 12));
            panel.add(locationBox);
            panel.add(Box.createVerticalStrut(15));

            // Power fish checkbox
            JCheckBox powerFishCheck = new JCheckBox("Power Fish (drop all fish, no banking)");
            powerFishCheck.setForeground(Color.WHITE);
            powerFishCheck.setBackground(new Color(30, 30, 40));
            powerFishCheck.setFont(new Font("Segoe UI", Font.PLAIN, 12));
            powerFishCheck.setAlignmentX(Component.CENTER_ALIGNMENT);
            panel.add(powerFishCheck);
            panel.add(Box.createVerticalStrut(20));

            // Start button
            JButton startBtn = new JButton("Start Fishing!");
            startBtn.setFont(new Font("Segoe UI", Font.BOLD, 14));
            startBtn.setBackground(new Color(40, 160, 90));
            startBtn.setForeground(Color.WHITE);
            startBtn.setFocusPainted(false);
            startBtn.setAlignmentX(Component.CENTER_ALIGNMENT);
            startBtn.setMaximumSize(new Dimension(200, 35));
            startBtn.addActionListener(e -> {
                selectedLocation = (FishingLocation) locationBox.getSelectedItem();
                powerFish = powerFishCheck.isSelected();
                guiComplete = true;
                frame.dispose();
            });
            panel.add(startBtn);

            frame.setContentPane(panel);
            frame.setVisible(true);
        });
    }

    @Override
    public int onLoop() {
        if (!guiComplete || selectedLocation == null) {
            return 1000;
        }

        // Wait for login and initialize trackers
        if (!initialized) {
            currentStatus = "Waiting for login...";
            if (Players.getLocal() == null || Skills.getExperience(Skill.FISHING) == 0) {
                return 1000;
            }
            startTime = System.currentTimeMillis();
            startXP = Skills.getExperience(Skill.FISHING);
            startLevel = Skills.getRealLevel(Skill.FISHING);
            lastXP = startXP;
            initialized = true;
            log("F2P Fisher initialized! Location: " + selectedLocation.displayName
                    + " | Power fish: " + powerFish);
            return 600;
        }

        // Coin check for deposit box locations (Harpoon/Cage need coins for Karamja travel)
        if (usesDepositBox()) {
            int coinsInInventory = Inventory.count("Coins");
            if (coinsInInventory < 30) {
                if (!Bank.isOpen()) {
                    Bank.open();
                    Sleep.sleepUntil(Bank::isOpen, 5000);
                    return 600;
                }
                int coinsInBank = Bank.count("Coins");
                int totalCoins = coinsInInventory + coinsInBank;
                if (totalCoins < 30) {
                    log("Stopping: not enough coins to travel to/from Karamja. "
                            + "Found " + totalCoins + " coin(s) total (inventory + bank). Need at least 30.");
                    stop();
                    return 600;
                }
                Bank.withdrawAll("Coins");
                Sleep.sleep(300, 600);
                Bank.close();
                Sleep.sleepUntil(() -> !Bank.isOpen(), 3000);
                return 600;
            }
        }

        // Track fish caught via XP gain
        int currentXP = Skills.getExperience(Skill.FISHING);
        if (currentXP > lastXP) {
            fishCaught++;
            lastXP = currentXP;
        }

        State state = getState();

        switch (state) {
            case EQUIPPING:
                currentStatus = "Checking gear...";
                if (!Bank.isOpen()) {
                    currentStatus = "Walking to bank for gear...";
                    Bank.open();
                    Sleep.sleepUntil(Bank::isOpen, 3000);
                    return 600;
                }
                // Withdraw tool
                if (!Inventory.contains(selectedLocation.toolName)) {
                    if (Bank.contains(selectedLocation.toolName)) {
                        log("Withdrawing " + selectedLocation.toolName + " from bank.");
                        Bank.withdraw(selectedLocation.toolName, 1);
                        Sleep.sleep(300, 500);
                    } else {
                        log("ERROR: No " + selectedLocation.toolName + " in bank! Cannot fish. Stopping script.");
                        Bank.close();
                        stop();
                        return 600;
                    }
                }
                // Withdraw feathers if using Lure
                if (selectedLocation.action.equals("Lure") && !Inventory.contains("Feather")) {
                    if (Bank.contains("Feather")) {
                        log("Withdrawing feathers from bank.");
                        Bank.withdrawAll("Feather");
                        Sleep.sleep(300, 500);
                    } else {
                        log("ERROR: No feathers in bank! Cannot lure fish. Stopping script.");
                        Bank.close();
                        stop();
                        return 600;
                    }
                }
                Bank.close();
                Sleep.sleepUntil(() -> !Bank.isOpen(), 3000);
                gearReady = true;
                log("Gear ready! Tool: " + selectedLocation.toolName);
                break;

            case DROPPING:
                currentStatus = "Dropping fish...";
                for (String fishName : selectedLocation.fishNames) {
                    Inventory.dropAll(fishName);
                }
                Sleep.sleep(300, 600);
                break;

            case WALKING_TO_BANK:
                currentStatus = "Walking to bank...";
                Bank.open();
                Sleep.sleepUntil(Bank::isOpen, 2000);
                break;

            case DEPOSITING:
                if (DepositBox.isOpen()) {
                    currentStatus = "Depositing...";
                    DepositBox.depositAllExcept(selectedLocation.toolName, "Coins");
                    Sleep.sleep(600, 1000);
                    DepositBox.close();
                    Sleep.sleepUntil(() -> !DepositBox.isOpen(), 3000);
                } else {
                    // Find the deposit box by its object ID
                    GameObject depositBox = GameObjects.closest(g -> g != null
                            && g.getID() == DEPOSIT_BOX_ID);
                    if (depositBox != null) {
                        currentStatus = "Opening deposit box...";
                        depositBox.interact("Deposit");
                        Sleep.sleepUntil(DepositBox::isOpen, 5000);
                    } else {
                        // Not rendered yet - walk to the deposit box tile
                        currentStatus = "Walking to deposit box...";
                        Walking.walk(DEPOSIT_BOX_TILE);
                        Sleep.sleepUntil(() -> GameObjects.closest(g -> g != null
                                && g.getID() == DEPOSIT_BOX_ID) != null, 3000);
                    }
                }
                break;

            case BANKING:
                currentStatus = "Banking...";
                if (!Bank.isOpen()) {
                    Bank.open();
                    Sleep.sleepUntil(Bank::isOpen, 5000);
                    return 600;
                }
                // Deposit everything except the required tool (and feathers for lure)
                if (selectedLocation.action.equals("Lure")) {
                    Bank.depositAllExcept(selectedLocation.toolName, "Feather");
                } else {
                    Bank.depositAllExcept(selectedLocation.toolName);
                }
                Sleep.sleep(300, 500);
                // Ensure tool is still in inventory
                if (!Inventory.contains(selectedLocation.toolName)) {
                    if (Bank.contains(selectedLocation.toolName)) {
                        Bank.withdraw(selectedLocation.toolName, 1);
                        Sleep.sleep(300, 500);
                    } else {
                        log("No " + selectedLocation.toolName + " in bank! Stopping.");
                        stop();
                        return 600;
                    }
                }
                // Replenish feathers if using lure
                if (selectedLocation.action.equals("Lure") && !Inventory.contains("Feather")) {
                    if (Bank.contains("Feather")) {
                        Bank.withdrawAll("Feather");
                        Sleep.sleep(300, 500);
                    } else {
                        log("No feathers left! Stopping.");
                        stop();
                        return 600;
                    }
                }
                Bank.close();
                Sleep.sleepUntil(() -> !Bank.isOpen(), 3000);
                break;

            case WALKING_TO_FISH:
                currentStatus = "Walking to fishing spot...";
                Walking.walk(selectedLocation.fishingArea.getRandomTile());
                Sleep.sleepUntil(() -> selectedLocation.fishingArea.contains(Players.getLocal()), 3000);
                Sleep.sleep(Calculations.random(1000, 4000));
                break;

            case FISHING:
                // Antiban
                long now = System.currentTimeMillis();
                if (now - lastAntibanAction >= nextAntibanDelay) {
                    performAntiban();
                    lastAntibanAction = now;
                    nextAntibanDelay = Calculations.random(20000, 60000);
                }

                // Already fishing? Just wait
                if (Players.getLocal().getAnimation() != -1) {
                    currentStatus = "Fishing...";
                    // Micro-pause check
                    actionsSinceLastPause++;
                    if (actionsSinceLastPause >= Calculations.random(15, 40)) {
                        Sleep.sleep(Calculations.random(300, 1200));
                        actionsSinceLastPause = 0;
                    }
                    return Calculations.random(600, 1200);
                }

                // Find fishing spot
                NPC fishingSpot = NPCs.closest(n -> n != null
                        && n.hasAction(selectedLocation.action)
                        && selectedLocation.fishingArea.contains(n));

                if (fishingSpot != null) {
                    currentStatus = "Clicking fishing spot...";
                    Sleep.sleep(Calculations.random(1000, 4000));
                    fishingSpot.interact(selectedLocation.action);
                    Sleep.sleepUntil(() -> Players.getLocal().getAnimation() != -1, 5000);
                } else {
                    currentStatus = "Waiting for fishing spot...";
                    Sleep.sleep(500, 1000);
                }
                break;
        }

        return Calculations.random(300, 800);
    }

    private boolean usesDepositBox() {
        return selectedLocation == FishingLocation.KARAMJA_LOBSTER
                || selectedLocation == FishingLocation.KARAMJA_SWORDFISH;
    }

    private State getState() {
        // Check if we have the required tool (and bait for lure)
        boolean hasTool = Inventory.contains(selectedLocation.toolName);
        boolean needsBait = selectedLocation.action.equals("Lure");
        boolean hasBait = !needsBait || Inventory.contains("Feather");

        if (!hasTool || !hasBait) {
            if (!gearReady) {
                return State.EQUIPPING;
            }
            // Already been fishing but ran out of bait or lost tool
            if (Bank.isOpen()) {
                return State.BANKING;
            }
            return State.WALKING_TO_BANK;
        }

        // Inventory full
        if (Inventory.isFull()) {
            if (powerFish) {
                return State.DROPPING;
            }
            if (usesDepositBox()) {
                return State.DEPOSITING;
            }
            if (Bank.isOpen()) {
                return State.BANKING;
            }
            return State.WALKING_TO_BANK;
        }

        // Not at fishing area
        if (!selectedLocation.fishingArea.contains(Players.getLocal())) {
            if (!usesDepositBox() && Bank.isOpen()) {
                return State.BANKING;
            }
            return State.WALKING_TO_FISH;
        }

        return State.FISHING;
    }

    private void performAntiban() {
        int action = Calculations.random(1, 8);
        switch (action) {
            case 1:
                currentStatus = "Antiban - Hovering fishing skill";
                Tabs.open(Tab.SKILLS);
                Sleep.sleep(400, 800);
                org.dreambot.api.wrappers.widgets.WidgetChild fishWidget =
                        org.dreambot.api.methods.widget.Widgets.get(320, 19);
                if (fishWidget != null && fishWidget.isVisible()) {
                    Rectangle bounds = fishWidget.getRectangle();
                    if (bounds != null) {
                        int mx = bounds.x + Calculations.random(2, bounds.width - 2);
                        int my = bounds.y + Calculations.random(2, bounds.height - 2);
                        Mouse.move(new Point(mx, my));
                        Sleep.sleep(Calculations.random(3000, 8000));
                    }
                }
                Tabs.open(Tab.INVENTORY);
                Sleep.sleep(200, 500);
                log("[Antiban] Hovered fishing skill");
                break;
            case 2:
                currentStatus = "Antiban - Camera rotation";
                Camera.rotateTo(Calculations.random(0, 2048), Calculations.random(128, 383));
                log("[Antiban] Camera rotation");
                break;
            case 3:
                currentStatus = "Antiban - Mouse off screen";
                Mouse.moveOutsideScreen();
                Sleep.sleep(Calculations.random(2000, 8000));
                log("[Antiban] Mouse off screen");
                break;
            case 4:
                currentStatus = "Antiban - Small camera adjust";
                int smallYaw = Camera.getYaw() + Calculations.random(-200, 200);
                Camera.rotateTo(smallYaw, Camera.getPitch());
                log("[Antiban] Small camera adjust");
                break;
            case 5:
                currentStatus = "Antiban - Random mouse move";
                Mouse.move(new Point(Calculations.random(50, 700), Calculations.random(50, 450)));
                Sleep.sleep(200, 600);
                log("[Antiban] Random mouse move");
                break;
            case 6:
                currentStatus = "Antiban - Brief AFK";
                Mouse.moveOutsideScreen();
                int afkTime = Calculations.random(5000, 25000);
                log("[Antiban] AFK for " + (afkTime / 1000) + "s");
                Sleep.sleep(afkTime);
                break;
            case 7:
                currentStatus = "Antiban - Brief idle";
                Sleep.sleep(Calculations.random(500, 2000));
                log("[Antiban] Brief idle");
                break;
            default:
                break;
        }
    }

    @Override
    public void onPaint(Graphics g) {
        Graphics2D g2 = (Graphics2D) g;
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

        if (!initialized) {
            g2.setFont(new Font("Segoe UI", Font.BOLD, 12));
            g2.setColor(new Color(100, 200, 255));
            g2.drawString("Status: Waiting for setup...", 8, 337);
            return;
        }

        long elapsed = System.currentTimeMillis() - startTime;
        int currentXP = Skills.getExperience(Skill.FISHING);
        int xpGained = currentXP - startXP;
        int currentLevel = Skills.getRealLevel(Skill.FISHING);
        int levelsGained = currentLevel - startLevel;
        long xpPerHour = elapsed > 0 ? (long) (xpGained * 3600000.0 / elapsed) : 0;
        long fishPerHour = elapsed > 0 ? (long) (fishCaught * 3600000.0 / elapsed) : 0;
        String timeStr = formatTime(elapsed);

        int cx = 7, cy = 338, cw = 506, ch = 162;

        // Status above paint
        if (paintVisible) {
            g2.setFont(new Font("Segoe UI", Font.BOLD, 12));
            g2.setColor(new Color(0, 0, 0, 180));
            g2.drawString("Status: " + currentStatus, cx + 2, cy - 7);
            g2.setColor(new Color(100, 200, 255));
            g2.drawString("Status: " + currentStatus, cx + 1, cy - 8);
        }

        if (paintVisible) {
            // Background
            GradientPaint bg = new GradientPaint(cx, cy, new Color(10, 20, 40, 220), cx, cy + ch, new Color(15, 30, 55, 240));
            g2.setPaint(bg);
            g2.fillRoundRect(cx, cy, cw, ch, 10, 10);

            // Border
            g2.setStroke(new BasicStroke(1.5f));
            g2.setColor(new Color(60, 160, 220, 180));
            g2.drawRoundRect(cx, cy, cw, ch, 10, 10);

            // Title bar
            GradientPaint titleGrad = new GradientPaint(cx, cy, new Color(30, 130, 200, 200), cx + cw, cy, new Color(20, 80, 160, 200));
            g2.setPaint(titleGrad);
            g2.fillRoundRect(cx + 1, cy + 1, cw - 2, 22, 9, 9);
            g2.fillRect(cx + 1, cy + 14, cw - 2, 9);

            g2.setFont(new Font("Segoe UI", Font.BOLD, 13));
            g2.setColor(Color.WHITE);
            g2.drawString("F2P Fisher", cx + 10, cy + 16);

            // Time on right
            g2.setFont(new Font("Segoe UI", Font.PLAIN, 11));
            g2.setColor(new Color(200, 230, 255));
            int timeLblW = g2.getFontMetrics().stringWidth(timeStr);
            g2.drawString(timeStr, cx + cw - timeLblW - 50, cy + 16);

            // Divider
            g2.setColor(new Color(60, 160, 220, 80));
            g2.drawLine(cx + 8, cy + 24, cx + cw - 8, cy + 24);

            // Stats
            int leftX = cx + 14;
            int row = cy + 40;
            int rowH = 16;

            g2.setFont(new Font("Segoe UI", Font.PLAIN, 12));

            drawStat(g2, leftX, row, "Location", selectedLocation.displayName, new Color(200, 200, 220));
            row += rowH;
            drawStat(g2, leftX, row, "Mode", powerFish ? "Power Fish" : "Bank", new Color(200, 200, 220));
            row += rowH;
            drawStat(g2, leftX, row, "Level", currentLevel + " (+" + levelsGained + ")", new Color(100, 230, 160));
            row += rowH;

            // XP to level + TTL
            try {
                int xpToLevel = Skills.getExperienceToLevel(Skill.FISHING);
                String ttl = "N/A";
                if (xpPerHour > 0) {
                    long ttlMs = (long) ((double) xpToLevel / xpPerHour * 3600000);
                    ttl = formatTime(ttlMs);
                }
                drawStat(g2, leftX, row, "XP to Lvl", formatNumber(xpToLevel) + " / TTL: " + ttl, new Color(100, 230, 160));
            } catch (Exception ignored) {
                drawStat(g2, leftX, row, "XP to Lvl", "N/A", new Color(100, 230, 160));
            }
            row += rowH;

            drawStat(g2, leftX, row, "XP Gained", formatNumber(xpGained) + " (" + formatNumber(xpPerHour) + "/hr)", new Color(100, 200, 255));
            row += rowH;

            // Fish caught
            drawStat(g2, leftX, row, "Fish", fishCaught + " (" + formatNumber(fishPerHour) + "/hr)", new Color(255, 200, 80));
        }

        // Toggle button
        int bx = toggleButton.x, by = toggleButton.y, bw = toggleButton.width, bh = toggleButton.height;
        g2.setColor(paintVisible ? new Color(30, 130, 200, 220) : new Color(180, 50, 50, 220));
        g2.fillRoundRect(bx, by, bw, bh, 8, 8);
        g2.setColor(new Color(255, 255, 255, 200));
        g2.drawRoundRect(bx, by, bw, bh, 8, 8);
        g2.setFont(new Font("Segoe UI", Font.BOLD, 10));
        g2.setColor(Color.WHITE);
        String btnLabel = paintVisible ? "Hide" : "Show";
        int lblW = g2.getFontMetrics().stringWidth(btnLabel);
        g2.drawString(btnLabel, bx + (bw - lblW) / 2, by + 13);
    }

    private void drawStat(Graphics2D g2, int x, int y, String label, String value, Color valueColor) {
        g2.setColor(new Color(150, 150, 170));
        g2.drawString(label + ": ", x, y);
        int labelW = g2.getFontMetrics().stringWidth(label + ": ");
        g2.setColor(valueColor);
        g2.drawString(value, x + labelW, y);
    }

    @Override
    public void mouseClicked(MouseEvent e) {}

    @Override
    public void mousePressed(MouseEvent e) {
        if (toggleButton.contains(e.getPoint())) {
            paintVisible = !paintVisible;
        }
    }

    @Override
    public void mouseReleased(MouseEvent e) {}
    @Override
    public void mouseEntered(MouseEvent e) {}
    @Override
    public void mouseExited(MouseEvent e) {}

    private String formatTime(long ms) {
        long seconds = ms / 1000;
        long minutes = seconds / 60;
        long hours = minutes / 60;
        return String.format("%02d:%02d:%02d", hours, minutes % 60, seconds % 60);
    }

    private String formatNumber(long num) {
        if (num >= 1_000_000) return String.format("%.2fM", num / 1_000_000.0);
        if (num >= 1_000) return String.format("%.1fK", num / 1_000.0);
        return String.valueOf(num);
    }
}

