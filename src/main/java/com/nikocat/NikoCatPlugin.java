package com.nikocat;

import com.google.inject.Inject;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Random;
import net.runelite.api.Animation;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Item;
import net.runelite.api.ItemComposition;
import net.runelite.api.ItemContainer;
import net.runelite.api.MenuAction;
import net.runelite.api.ModelData;
import net.runelite.api.NPCComposition;
import net.runelite.api.Perspective;
import net.runelite.api.Player;
import net.runelite.api.Point;
import net.runelite.api.RuneLiteObject;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.ClientTick;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.widgets.Widget;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.OverlayUtil;

@PluginDescriptor(
        name = "Niko the Cat"
)
public class NikoCatPlugin extends Plugin
{
    // Her name. Shown in the right-click menu and in chat.
    private static final String CAT_NAME = "Niko";

    private static final int CAT_NPC_ID = 1619;

    // 128 = original size. Smaller numbers make the cat smaller.
    private static final int CAT_SCALE = 64;

    // Colours the model uses (found with the detective code)
    private static final short GREY = 61;
    private static final short DARK = 16;
    private static final short COLLAR = -1122;
    private static final short WHITE = 127;
    private static final short EYES = 123;
    private static final short YELLOW = 11200;

    // Fur tuning knobs, as fractions of the cat's height
    private static final double PAW_HEIGHT = 0.10;
    private static final double CHEST_DROP = 0.12;
    private static final double CHEST_RADIUS = 0.11;
    private static final double SHOULDER_CUTOFF = 0.05;

    // Following knobs (128 = one tile)
    private static final double FOLLOW_GAP = 256;
    private static final double START_MARGIN = 40;
    private static final double STOP_MARGIN = 8;
    private static final double SPEED_GAIN = 0.08;
    private static final double MIN_SPEED = 3.0;
    private static final double MAX_SPEED = 20.0;
    private static final int TURN_SPEED = 40;
    private static final double RESET_DISTANCE = 1024;

    // Animation numbers from Kimba
    private static final int IDLE_ANIM = 317;
    private static final int WALK_ANIM = 2662;

    // Meowing knobs
    // She says something every so often: a random wait between these two numbers (in seconds)
    private static final int MEOW_MIN_SECONDS = 30;
    private static final int MEOW_MAX_SECONDS = 90;
    // How long the text stays above her head (in seconds)
    private static final int TEXT_SECONDS = 3;
    // How high above her the text floats. Bigger = higher.
    private static final int TEXT_HEIGHT = 100;

    // Petting and talking knobs
    // How close your mouse must be to her (in screen pixels) to get the menu options
    private static final int PET_CLICK_RADIUS = 40;
    // How high up her body the click spot is (game units). Bigger = higher.
    private static final int PET_CLICK_HEIGHT = 20;
    // Where the options sit in the right-click menu. 1 = just above Cancel.
    private static final int MENU_POSITION = 1;
    // true = her talk lines also appear in your chat box, not only above her head
    private static final boolean TALK_IN_CHAT = true;

    // Feeding knobs
    // Any item whose name contains one of these words counts as food for her
    private static final String[] FOOD_WORDS = {"chicken"};
    // ...unless its name contains one of these
    private static final String[] NOT_FOOD_WORDS = {"burnt", "cooked chicken pie"};

    // Set to true to hear her English lines without owning the Catspeak amulet (for testing)
    private static final boolean FORCE_ENGLISH_FOR_TESTING = false;

    // What she says in cat language (no amulet)
    private static final String[] MEOWS = {
            "Meow!",
            "Mew!",
            "Mrrp?",
            "Prrr...",
            "Meow meow!",
            "Mrow!"
    };
    private static final String[] PURRS = {
            "Prrrrr...",
            "Purr purr purr",
            "Mrrrrow~",
            "Prrr!",
            "*happy purring*"
    };
    private static final String[] TALKS = {
            "Meow?",
            "Mrrp! Mrow mrow.",
            "*blinks slowly at you*",
            "Prrr... mew.",
            "*headbutts your leg*",
            "Meow!",
            "*stares at you thoughtfully*"
    };
    private static final String[] EATS = {
            "*nom nom nom*",
            "Mrrrow! *munch*",
            "*gobbles it up*",
            "Rrrrrrpp! *crunch*"
    };

    // What she says in English (wearing the Catspeak amulet). Change these to sound like Niko!
    private static final String[] ENGLISH_MEOWS = {
            "Are we there yet?",
            "Nice day for a walk.",
            "Gotta get them birds!",
            "Oooh! Is that a mouse?",
            "Can we stop for treats?"
    };
    private static final String[] ENGLISH_PURRS = {
            "Mmm, that's the spot.",
            "I love you too, mama.",
            "A little to the left..."
    };
    private static final String[] ENGLISH_TALKS = {
            "I love you mama!",
            "Adventure? I'm in!",
            "Did someone say treats?",
            "Is there any chicken?",
            "Is there a little treat for Niko?"
    };
    private static final String[] ENGLISH_EATS = {
            "Chicken! My favourite!",
            "Mmm. More, please.",
            "You may stay. For now.",
            "Finally, some good service."
    };

    @Inject
    private Client client;

    @Inject
    private OverlayManager overlayManager;

    private final CatOverlay overlay = new CatOverlay();
    private final Random random = new Random();

    private RuneLiteObject cat;

    // The path you've walked. She follows it so she doesn't cut through walls.
    private final Deque<LocalPoint> trail = new ArrayDeque<>();
    private double catX;
    private double catY;
    private int catPlane;
    private int catFacing;
    private boolean moving;
    private boolean needsReset = true;
    private WorldPoint lastWorld;
    private int currentAnim = -1;

    private long nextMeowAt;
    private long textUntil;
    private String meowText = "";

    @Override
    protected void startUp()
    {
        overlayManager.add(overlay);
        scheduleNextMeow();
    }

    @Override
    protected void shutDown()
    {
        overlayManager.remove(overlay);
        if (cat != null)
        {
            cat.setActive(false);
            cat = null;
        }
        trail.clear();
        needsReset = true;
        moving = false;
        lastWorld = null;
        currentAnim = -1;
    }

    private void scheduleNextMeow()
    {
        int seconds = MEOW_MIN_SECONDS + random.nextInt(Math.max(1, MEOW_MAX_SECONDS - MEOW_MIN_SECONDS + 1));
        nextMeowAt = System.currentTimeMillis() + seconds * 1000L;
    }

    // Are you wearing a Catspeak amulet? Checks the name of whatever is in the amulet slot.
    private boolean wearingCatspeak()
    {
        if (FORCE_ENGLISH_FOR_TESTING)
        {
            return true;
        }

        // 94 = the container that holds your worn equipment, 2 = the amulet slot
        ItemContainer worn = client.getItemContainer(94);
        if (worn == null)
        {
            return false;
        }

        Item amulet = worn.getItem(2);
        if (amulet == null || amulet.getId() <= 0)
        {
            return false;
        }

        ItemComposition def = client.getItemDefinition(amulet.getId());
        return def != null && def.getName() != null && def.getName().toLowerCase().contains("catspeak");
    }

    // Picks a random line: English if you're wearing the amulet, cat language if not
    private String pick(String[] catLines, String[] englishLines)
    {
        String[] lines = wearingCatspeak() ? englishLines : catLines;
        return lines[random.nextInt(lines.length)];
    }

    // If you've clicked an item in your inventory ("Use"), returns its name. Otherwise null.
    private String selectedItemName()
    {
        Widget selected = client.getSelectedWidget();
        if (selected == null)
        {
            return null;
        }

        int id = selected.getItemId();
        if (id <= 0)
        {
            return null;
        }

        ItemComposition def = client.getItemDefinition(id);
        return def == null ? null : def.getName();
    }

    // Is this something she'd eat?
    private boolean isFood(String itemName)
    {
        if (itemName == null)
        {
            return false;
        }

        String lower = itemName.toLowerCase();
        for (String bad : NOT_FOOD_WORDS)
        {
            if (lower.contains(bad))
            {
                return false;
            }
        }
        for (String word : FOOD_WORDS)
        {
            if (lower.contains(word))
            {
                return true;
            }
        }
        return false;
    }

    @Subscribe
    public void onGameStateChanged(GameStateChanged event)
    {
        if (event.getGameState() == GameState.LOADING)
        {
            needsReset = true;
        }
    }

    // Runs every 0.6 seconds: makes sure she exists, records where you've been, and decides when to meow
    @Subscribe
    public void onGameTick(GameTick event)
    {
        if (client.getGameState() != GameState.LOGGED_IN)
        {
            return;
        }

        Player player = client.getLocalPlayer();
        if (player == null)
        {
            return;
        }

        LocalPoint here = player.getLocalLocation();
        if (here == null)
        {
            return;
        }

        if (cat == null)
        {
            cat = createCat();
            if (cat == null)
            {
                return;
            }
            needsReset = true;
        }

        // Time for a meow?
        long now = System.currentTimeMillis();
        if (now >= nextMeowAt)
        {
            meowText = pick(MEOWS, ENGLISH_MEOWS);
            textUntil = now + TEXT_SECONDS * 1000L;
            scheduleNextMeow();
        }

        // Did you teleport? Compare where you are on the world map with last tick
        WorldPoint nowWorld = player.getWorldLocation();
        boolean jumped = lastWorld == null
                || nowWorld.getPlane() != lastWorld.getPlane()
                || nowWorld.distanceTo(lastWorld) > 3;
        lastWorld = nowWorld;

        int plane = client.getPlane();
        double dx = here.getX() - catX;
        double dy = here.getY() - catY;
        double distance = Math.sqrt(dx * dx + dy * dy);

        if (needsReset || jumped || plane != catPlane || distance > RESET_DISTANCE)
        {
            // Put her next to you and start a fresh trail
            catX = here.getX() + 128;
            catY = here.getY();
            catPlane = plane;
            catFacing = player.getOrientation();
            trail.clear();
            trail.addLast(here);
            needsReset = false;
            moving = false;
            currentAnim = -1;
            cat.setOrientation(catFacing);
            cat.setLocation(new LocalPoint((int) catX, (int) catY), catPlane);
            cat.setActive(false);
            cat.setActive(true);
            return;
        }

        LocalPoint last = trail.peekLast();
        if (last == null || last.getX() != here.getX() || last.getY() != here.getY())
        {
            trail.addLast(here);
        }

        // Don't let the trail grow forever
        while (trail.size() > 40)
        {
            trail.removeFirst();
        }
    }

    // Runs every frame (about 50 times a second): moves her smoothly towards you
    @Subscribe
    public void onClientTick(ClientTick event)
    {
        Player player = client.getLocalPlayer();
        if (cat == null || player == null || client.getGameState() != GameState.LOGGED_IN || needsReset)
        {
            return;
        }

        LocalPoint playerPos = player.getLocalLocation();
        if (playerPos == null)
        {
            return;
        }

        // How far is she from you, compared with how far she likes to stay?
        double pdx = playerPos.getX() - catX;
        double pdy = playerPos.getY() - catY;
        double excess = Math.sqrt(pdx * pdx + pdy * pdy) - FOLLOW_GAP;

        // Start and stop at different distances so she doesn't flicker between the two
        if (!moving && excess > START_MARGIN)
        {
            moving = true;
        }
        else if (moving && excess < STOP_MARGIN)
        {
            moving = false;
        }

        if (moving)
        {
            playAnimation(WALK_ANIM);

            // Head for the next point on your trail, dropping points she's already reached
            LocalPoint target = trail.peekFirst();
            while (target != null && trail.size() > 1
                    && Math.hypot(target.getX() - catX, target.getY() - catY) < 48)
            {
                trail.removeFirst();
                target = trail.peekFirst();
            }
            if (target == null)
            {
                target = playerPos;
            }

            double dx = target.getX() - catX;
            double dy = target.getY() - catY;
            double dist = Math.sqrt(dx * dx + dy * dy);

            if (dist > 1)
            {
                // The further behind she is, the faster she goes
                double speed = Math.max(MIN_SPEED, Math.min(MAX_SPEED, excess * SPEED_GAIN));
                speed = Math.min(speed, dist);
                catX += dx / dist * speed;
                catY += dy / dist * speed;

                // 0 = facing south, 512 = west, 1024 = north, 1536 = east
                int desired = (int) Math.round(Math.atan2(-dx, -dy) / (2 * Math.PI) * 2048) & 2047;
                int diff = ((desired - catFacing + 1024) & 2047) - 1024;
                catFacing = (catFacing + Math.max(-TURN_SPEED, Math.min(TURN_SPEED, diff))) & 2047;
            }
        }
        else
        {
            playAnimation(IDLE_ANIM);
        }

        cat.setOrientation(catFacing);
        cat.setLocation(new LocalPoint((int) catX, (int) catY), catPlane);

        // Also check whether your mouse is over her
        addMenuOptions();
    }

    // Called every frame from onClientTick: if your mouse is over her, adds options to the menu
    private void addMenuOptions()
    {
        if (cat == null || needsReset || client.getGameState() != GameState.LOGGED_IN || client.isMenuOpen())
        {
            return;
        }

        Point mouse = client.getMouseCanvasPosition();
        if (mouse == null)
        {
            return;
        }

        // Only react when the mouse is over the game view, not the side panels
        int left = client.getViewportXOffset();
        int top = client.getViewportYOffset();
        if (mouse.getX() < left || mouse.getX() > left + client.getViewportWidth()
                || mouse.getY() < top || mouse.getY() > top + client.getViewportHeight())
        {
            return;
        }

        // Where is she on the screen?
        LocalPoint pos = new LocalPoint((int) catX, (int) catY);
        Point spot = Perspective.localToCanvas(client, pos, catPlane, PET_CLICK_HEIGHT);
        if (spot == null)
        {
            return;
        }

        double dx = mouse.getX() - spot.getX();
        double dy = mouse.getY() - spot.getY();
        if (Math.sqrt(dx * dx + dy * dy) > PET_CLICK_RADIUS)
        {
            return;
        }

        // Have you clicked an item in your inventory? Then offer to feed her if she'd eat it.
        String itemName = selectedItemName();
        if (itemName != null)
        {
            if (isFood(itemName))
            {
                // -1 puts it at the top of the menu, so a plain left-click feeds her
                client.createMenuEntry(-1)
                        .setOption("Use")
                        .setTarget("<col=ff9040>" + itemName + "</col><col=ffffff> -> <col=ffff00>" + CAT_NAME)
                        .setType(MenuAction.RUNELITE)
                        .onClick(e -> feedCat(itemName));
            }
            return;
        }

        client.createMenuEntry(MENU_POSITION)
                .setOption("Talk-to")
                .setTarget("<col=ffff00>" + CAT_NAME)
                .setType(MenuAction.RUNELITE)
                .onClick(e -> talkToCat());

        client.createMenuEntry(MENU_POSITION)
                .setOption("Pet")
                .setTarget("<col=ffff00>" + CAT_NAME)
                .setType(MenuAction.RUNELITE)
                .onClick(e -> petCat());
    }

    private void petCat()
    {
        meowText = pick(PURRS, ENGLISH_PURRS);
        textUntil = System.currentTimeMillis() + (TEXT_SECONDS + 1) * 1000L;
        // Don't let a random meow interrupt the purring
        scheduleNextMeow();
    }

    private void talkToCat()
    {
        String line = pick(TALKS, ENGLISH_TALKS);
        meowText = line;
        textUntil = System.currentTimeMillis() + (TEXT_SECONDS + 2) * 1000L;
        scheduleNextMeow();

        if (TALK_IN_CHAT)
        {
            client.addChatMessage(ChatMessageType.GAMEMESSAGE, "", "<col=ffff00>" + CAT_NAME + ":</col> " + line, null);
        }
    }

    private void feedCat(String itemName)
    {
        meowText = pick(EATS, ENGLISH_EATS);
        textUntil = System.currentTimeMillis() + (TEXT_SECONDS + 2) * 1000L;
        scheduleNextMeow();

        client.addChatMessage(ChatMessageType.GAMEMESSAGE, "", "You give " + CAT_NAME + " some " + itemName.toLowerCase() + ".", null);
    }

    private void playAnimation(int id)
    {
        if (cat == null || id == currentAnim)
        {
            return;
        }
        currentAnim = id;
        Animation anim = client.loadAnimation(id);
        cat.setAnimation(anim);
        cat.setShouldLoop(true);
    }

    // Draws the yellow text above her head
    private class CatOverlay extends Overlay
    {
        CatOverlay()
        {
            setPosition(OverlayPosition.DYNAMIC);
            setLayer(OverlayLayer.ABOVE_SCENE);
        }

        @Override
        public Dimension render(Graphics2D graphics)
        {
            if (cat == null || needsReset || System.currentTimeMillis() > textUntil)
            {
                return null;
            }

            LocalPoint pos = new LocalPoint((int) catX, (int) catY);
            Point spot = Perspective.getCanvasTextLocation(client, graphics, pos, meowText, TEXT_HEIGHT);
            if (spot != null)
            {
                OverlayUtil.renderTextLocation(graphics, spot, meowText, Color.YELLOW);
            }
            return null;
        }
    }

    private RuneLiteObject createCat()
    {
        NPCComposition comp = client.getNpcDefinition(CAT_NPC_ID);
        if (comp == null || comp.getModels() == null)
        {
            return null;
        }

        int[] modelIds = comp.getModels();
        ModelData[] parts = new ModelData[modelIds.length];
        for (int i = 0; i < modelIds.length; i++)
        {
            parts[i] = client.loadModelData(modelIds[i]);
        }

        ModelData merged = client.mergeModels(parts);

        // Apply the cat's own colours first
        short[] from = comp.getColorToReplace();
        short[] to = comp.getColorToReplaceWith();
        if (from != null && to != null)
        {
            for (int i = 0; i < from.length; i++)
            {
                merged.recolor(from[i], to[i]);
            }
        }

        applyTuxedo(merged);

        merged.scale(CAT_SCALE, CAT_SCALE, CAT_SCALE);

        RuneLiteObject obj = client.createRuneLiteObject();
        obj.setModel(merged.light(64, 850, -30, -50, -30));
        return obj;
    }

    // Turns the grey and dark fur black, paints white paws and a white chest, and makes the eyes yellow
    private void applyTuxedo(ModelData model)
    {
        short[] colours = model.getFaceColors();
        float[] vx = model.getVerticesX();
        float[] vy = model.getVerticesY();
        float[] vz = model.getVerticesZ();
        int[] a = model.getFaceIndices1();
        int[] b = model.getFaceIndices2();
        int[] c = model.getFaceIndices3();
        int faces = model.getFaceCount();

        // Find the lowest and highest points of the cat (in the game, bigger Y = lower down)
        float minY = Float.MAX_VALUE;
        float maxY = -Float.MAX_VALUE;
        for (int i = 0; i < model.getVerticesCount(); i++)
        {
            minY = Math.min(minY, vy[i]);
            maxY = Math.max(maxY, vy[i]);
        }
        double height = maxY - minY;

        // Work out the centre of every face, and where the collar is
        double[] cx = new double[faces];
        double[] cy = new double[faces];
        double[] cz = new double[faces];
        double collarX = 0;
        double collarY = 0;
        double collarZ = 0;
        double collarTopY = 0;
        int collarCount = 0;
        for (int f = 0; f < faces; f++)
        {
            cx[f] = (vx[a[f]] + vx[b[f]] + vx[c[f]]) / 3.0;
            cy[f] = (vy[a[f]] + vy[b[f]] + vy[c[f]]) / 3.0;
            cz[f] = (vz[a[f]] + vz[b[f]] + vz[c[f]]) / 3.0;
            if (colours[f] == COLLAR)
            {
                collarX += cx[f];
                collarY += cy[f];
                collarZ += cz[f];
                collarCount++;
            }
        }

        boolean hasCollar = collarCount > 0;
        if (hasCollar)
        {
            collarX /= collarCount;
            collarTopY = collarY / collarCount + SHOULDER_CUTOFF * height;
            collarY = collarY / collarCount + CHEST_DROP * height;
            collarZ /= collarCount;
        }

        for (int f = 0; f < faces; f++)
        {
            if (colours[f] == EYES)
            {
                colours[f] = YELLOW;
                continue;
            }

            if (colours[f] != GREY && colours[f] != DARK)
            {
                continue;
            }

            boolean white = false;
            if (cy[f] > maxY - PAW_HEIGHT * height)
            {
                white = true;
            }
            else if (hasCollar && cy[f] > collarTopY)
            {
                double dx = cx[f] - collarX;
                double dy = cy[f] - collarY;
                double dz = cz[f] - collarZ;
                if (Math.sqrt(dx * dx + dy * dy + dz * dz) < CHEST_RADIUS * height)
                {
                    white = true;
                }
            }

            colours[f] = white ? WHITE : DARK;
        }
    }
}