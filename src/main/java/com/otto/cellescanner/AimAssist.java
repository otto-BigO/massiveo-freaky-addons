package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.item.EntityArmorStand;
import net.minecraft.entity.monster.IMob;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemAxe;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemSword;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MathHelper;
import net.minecraft.util.Vec3;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.util.MovingObjectPosition;
import net.minecraftforge.client.event.MouseEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/**
 * Pulls the crosshair towards the player you are fighting. It helps, it does
 * not take over: only somebody in front of you, in range and in sight, and
 * never somebody on your friends list.
 *
 * It aims for the part of them closest to where you already look, so the
 * camera turns as little as it has to. While you are on them it only follows
 * along, and if you flick away it lets go, because who to fight is up to you.
 */
public final class AimAssist {

    public static final AimAssist INSTANCE = new AimAssist();

    /** How who it is on is shown, in the order of CelleConfig.aimAssistMark. */
    static final String[] MARKS = {"Fra", "Figur", "Outline", "Puls"};

    private EntityLivingBase target;
    private long lastClick, letGoUntil, lastFrame;
    private float lastYaw = Float.NaN, lastPitch;
    private EntityLivingBase followed;
    private float followedYaw, followedPitch;
    // Click assist
    private int yourClicks, wUp, sprintDown;
    private double credit, need = 1.0;  // time saved up for the next click, and how much it takes
    private EntityLivingBase clickedAt; // who it has begun to click at
    private int sinceOn = 100;          // ticks since the crosshair was last on them
    private static java.lang.reflect.Field missWait;
    private static boolean noMissWait;
    private EntityPlayer struck;        // the last one hit at a run, how long ago, and how hurt they were
    private int sinceStruck, hurtBefore;
    private int blockLeft;              // ticks the block of a block-hit is still held
    private int blockFor;               // how long the block that is coming is to be held
    private int blockIn = -1;           // ticks until a block that is coming, -1 with none
    private int blockRest;              // ticks before a swing of theirs can bring the next one
    private int tapIn = -1;             // ticks until W goes up, -1 with no tap coming
    private int tapFor;                 // how long it stays up
    private boolean wBack;              // W goes down again this tick
    private int incoming = UNKNOWN;     // ticks until it is time to block for their next hit, below 0 when it is late
    private int braces;                 // flashes made for that hit
    private int hurtWas;                // the player's own hurtTime a tick ago
    private final Hands hands = new Hands(new java.util.Random());
    private boolean ranAtHit;           // was sprinting when that hit was made

    /** How long to wait for the server to say that a hit counted. */
    private static final int ANSWER_TICKS = 10;
    /** How long sprint is held after a tap at the least: past the next hit that counts. */
    private static final int SPRINT_TICKS = 12;
    /** Ticks after a hit before the same one can be hurt again. */
    private static final int HURT_TICKS = 10;
    /** No hit of theirs to count from. A hit more than LATE ticks late is not waited for. */
    private static final int UNKNOWN = -100, LATE = 3;
    /** How often a hand does not get the tap or the block done. */
    private static final double TAP_SLIPS = 0.06, BLOCK_SLIPS = 0.1;
    /** How near somebody has to swing for it to count as at you. */
    private static final double SWING_REACH = 4.5;

    private AimAssist() {
    }

    private static CelleConfig cfg() {
        return MassiveOsFreakyAddons.config;
    }

    public static void toggle() {
        cfg().aimAssistEnabled = !cfg().aimAssistEnabled;
        cfg().save();
        Toasts.show("Aim Assist", cfg().aimAssistEnabled ? "Til" : "Fra");
    }

    // ------------------------------------------------------------ who to aim at

    @SubscribeEvent
    public void onTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.START) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        EntityPlayerSP me = mc.thePlayer;
        if (me == null || mc.theWorld == null || !allowed(mc, me)) {
            target = null;
            if (me == null) {
                struck = null;
                wUp = sprintDown = blockLeft = blockRest = hurtWas = 0; // left the world: nothing carries over to the next
                blockIn = tapIn = -1;
                incoming = UNKNOWN;
                wBack = false;
            }
            if (me != null && mc.theWorld != null && cfg() != null) {
                clicks(mc, me); // a W-tap under way puts the keys back
            }
            return;
        }
        Vec3 eye = me.getPositionEyes(1f), look = me.getLook(1f);
        float cone = cfg().aimAssistFov / 2f;

        // Stay on the one it is on, with a little slack, and only change to
        // somebody clearly closer to the crosshair.
        float best = Float.MAX_VALUE;
        if (target != null) {
            float a = wanted(mc, me, target) ? angle(me, target, eye, look, cone * 1.25f) : -1f;
            if (a < 0f) {
                target = null;
            } else {
                best = a * 0.6f;
            }
        }
        if (PlayerLogger.isFigure(target)) {
            best = Float.MAX_VALUE; // somebody who is really there goes first
        } else if (target != null && target != mc.theWorld.getEntityByID(target.getEntityId())) {
            target = null; // a figure that is gone, or somebody who left
            best = Float.MAX_VALUE;
        }
        for (Entity en : mc.theWorld.loadedEntityList) {
            if (en == me || en == target || !(en instanceof EntityLivingBase)) {
                continue;
            }
            EntityLivingBase le = (EntityLivingBase) en;
            if (!wanted(mc, me, le)) {
                continue;
            }
            float a = angle(me, le, eye, look, cone);
            if (a >= 0f && a < best) {
                best = a;
                target = le;
            }
        }
        if (target == null) { // nobody there: the figure of somebody who logged out
            for (EntityLivingBase le : PlayerLogger.figures()) {
                float a = wanted(mc, me, le) ? angle(me, le, eye, look, cone) : -1f;
                if (a >= 0f && a < best) {
                    best = a;
                    target = le;
                }
            }
        }
        clicks(mc, me);
    }

    // ------------------------------------------------------------ click assist

    /** Is the crosshair on who it is aiming at? */
    private boolean onTarget(Minecraft mc) {
        MovingObjectPosition hit = mc.objectMouseOver;
        return target != null && hit != null && hit.typeOfHit == MovingObjectPosition.MovingObjectType.ENTITY
                && hit.entityHit == target;
    }

    /** Your own clicks, as they come in from the mouse. They count towards the clicks a second. */
    @SubscribeEvent
    public void onMouse(MouseEvent e) {
        Minecraft mc = Minecraft.getMinecraft();
        if (e.button != 0 || !e.buttonstate || mc.thePlayer == null || mc.currentScreen != null
                || cfg() == null || !cfg().aimAssistEnabled || !cfg().aimAssistClicks) {
            return;
        }
        if (mc.gameSettings.keyBindAttack.getKeyCode() != -100) {
            return; // attack is not on the left button: leave it alone
        }
        yourClicks++;
        if (target != null) {
            forgetMiss(mc);
        }
    }

    /**
     * After a swing at the air the game takes no click for half a second. Clicking from
     * the moment somebody is found would then cost the first real hit.
     */
    private static void forgetMiss(Minecraft mc) {
        if (noMissWait) {
            return;
        }
        try {
            if (missWait == null) {
                missWait = net.minecraftforge.fml.relauncher.ReflectionHelper.findField(Minecraft.class,
                        "leftClickCounter", "field_71429_W");
            }
            int wait = missWait.getInt(mc);
            if (wait > 0 && wait <= 10) { // far more after a menu: that one is not a miss
                missWait.setInt(mc, 0);
            }
        } catch (Exception ex) {
            noMissWait = true;
            System.err.println("[CelleScanner] Aim Assist cannot clear the wait after a miss: " + ex);
        }
    }

    /** Each tick, before the game reads the keys: add its own clicks, and the W-tap. */
    private void clicks(Minecraft mc, EntityPlayerSP me) {
        CelleConfig c = cfg();
        if (mc.currentScreen != null) {
            // The game let go of every key when the screen opened. Pressing W now would leave it down.
            if (wUp > 0 || wBack || sprintDown > 0) {
                KeyBinding.setKeyBindState(mc.gameSettings.keyBindForward.getKeyCode(), false);
                KeyBinding.setKeyBindState(mc.gameSettings.keyBindSprint.getKeyCode(), false);
            }
            if (blockLeft > 0) {
                KeyBinding.setKeyBindState(mc.gameSettings.keyBindUseItem.getKeyCode(), false);
            }
            wUp = sprintDown = yourClicks = blockLeft = blockRest = 0;
            blockIn = tapIn = -1;
            incoming = UNKNOWN;
            wBack = false;
            clickedAt = null;
            struck = null;
            credit = 0.0;
            return;
        }
        int attack = mc.gameSettings.keyBindAttack.getKeyCode();
        boolean clicking = System.currentTimeMillis() - lastClick < 250, hit = yourClicks > 0;
        if (c.aimAssistEnabled && c.aimAssistClicks && target != null && clicking) {
            mc.entityRenderer.getMouseOver(1f); // where the camera is now, not a frame ago
            boolean on = onTarget(mc);
            // From the moment somebody is found, not first when the crosshair gets there. Not
            // at one behind a wall, and not when you have just flicked away.
            if (on || me.canEntityBeSeen(target) && System.currentTimeMillis() >= letGoUntil) {
                // Yours count towards the clicks a second; it fills in the rest. Over twenty a second
                // that is more than one in a tick.
                double each = c.aimAssistCps / 20.0;
                credit = Math.max(-1.0, Math.min(each + need, credit + each - yourClicks));
                if ((clickedAt != target || on && sinceOn > 10) && yourClicks == 0) {
                    credit = Math.max(credit, need); // just found, or just reached: now, not in two ticks
                }
                clickedAt = target;
                forgetMiss(mc);
                while (credit >= need && blockLeft == 0) { // the game drops a click made while blocking
                    KeyBinding.onTick(attack);
                    credit -= need;
                    need = hands.click();
                    hit = true;
                }
            } else {
                credit = 0.0;
            }
            sinceOn = on ? 0 : sinceOn + 1;
        } else {
            credit = 0.0;
            clickedAt = null;
            sinceOn = 100;
        }
        yourClicks = 0;

        // When they hit you, the next one can land ten ticks later and usually does. That can be
        // seen coming, unlike a swing, which has landed by the time it is seen. Their server hears of
        // the block a ping late, so it starts that much sooner, and a little before like anybody bracing.
        if (me.hurtTime > hurtWas) {
            incoming = Math.max(1, HURT_TICKS - pingTicks(mc, me) - hands.pick("ahead", 0.5, 0, 1));
            braces = 0;
        } else if (incoming > -LATE) {
            incoming--;
        } else {
            incoming = UNKNOWN;
        }
        hurtWas = me.hurtTime;

        // W-tap: W up for a moment after a hit, then back as you hold it, with sprint held until
        // the next hit that counts. Every click on them stops the sprint, also those in between that
        // do nothing, so with sprint only touched the next real hit landed at a walk.
        int forward = mc.gameSettings.keyBindForward.getKeyCode(), sprint = mc.gameSettings.keyBindSprint.getKeyCode();
        if (struck != null) {
            // The server makes them flinch when a hit counts, and only then. That comes a ping
            // later, and still well before they can be hit again.
            boolean counted = struck.hurtResistantTime > hurtBefore;
            hurtBefore = struck.hurtResistantTime;
            if (counted && c.aimAssistBlockHit && canBlock(mc, me) && !hands.slips(BLOCK_SLIPS)) {
                // Blocking drops the sprint by itself, so it does the W-tap's job too.
                if (blockIn < 0 && blockLeft == 0) {
                    blockIn = hands.pick("after", 0.8, 0, 2);
                    blockFor = flash();
                }
                wUp = sprintDown = 0;
                tapIn = -1;
                wBack = false;
            } else if (counted && ranAtHit && wUp == 0 && tapIn < 0 && held(forward)
                    && (c.aimAssistWTap || c.aimAssistBlockHit)) {
                sprintDown = 0;
                KeyBinding.setKeyBindState(sprint, held(sprint));
                if (c.aimAssistWTap && !hands.slips(TAP_SLIPS)) {
                    int room = 8 - pingTicks(mc, me) * 3 / 2; // W has to be down again, there too, before the next hit
                    tapIn = hands.pick("tap", 0.8, 0, room < 4 ? 0 : room < 6 ? 1 : 2);
                    tapFor = hands.pick("up", 2.1, 1, Math.max(1, Math.min(4, room - tapIn)));
                } else {
                    sprintDown = SPRINT_TICKS; // no tap this time, only back into the run
                }
            }
            if (counted || ++sinceStruck > ANSWER_TICKS || struck.isDead) {
                struck = null;
            }
        }
        // Block for their next hit. Your own goes first when it can count. With a click made in this
        // tick the block can come in the same one: the game does the hit before the block.
        boolean yours = c.aimAssistClicks && clicking && target != null && target.hurtResistantTime <= 11
                && !(hit && target.hurtResistantTime <= 10) && onTarget(mc);
        if (c.aimAssistEnabled && c.aimAssistBlockHit && c.aimAssistBlockWhenHit && target != null) {
            boolean due = incoming <= 0 && incoming != UNKNOWN && braces < 2 && blockLeft == 0 && !yours;
            // Theirs may come a little late, so a second flash follows the first.
            if (due && (braces == 0 || blockRest == 0) && canBlock(mc, me) && threat(mc, me, false)) {
                blockIn = 0;
                blockFor = flash();
                ranAtHit = me.isSprinting();
                braces++;
            } else if (incoming == UNKNOWN && blockIn < 0 && blockLeft == 0 && blockRest == 0 && !yours
                    && canBlock(mc, me) && threat(mc, me, true)) {
                // They swing and have not hit you lately, so there is no rhythm to go by: as fast as one reacts.
                blockIn = hands.pick("react", 1.8, 1, 4);
                blockFor = flash();
                ranAtHit = me.isSprinting();
            }
        }
        if (blockLeft > 0) {
            if (--blockLeft == 0) {
                int use = mc.gameSettings.keyBindUseItem.getKeyCode();
                KeyBinding.setKeyBindState(use, held(use));
                blockRest = braces == 1 ? 1 : hands.pick("rest", 2.0, 1, 4);
                if (ranAtHit && held(forward)) {
                    sprintDown = SPRINT_TICKS; // back into the run for the next hit
                }
            }
        } else if (blockRest > 0) {
            blockRest--;
        }
        if (blockIn == 0 && canBlock(mc, me)) {
            int use = mc.gameSettings.keyBindUseItem.getKeyCode();
            KeyBinding.setKeyBindState(use, true);
            KeyBinding.onTick(use);
            blockLeft = blockFor;
        }
        if (blockIn >= 0) {
            blockIn--;
        }
        if (tapIn == 0) {
            wUp = held(forward) ? tapFor : 0;
        }
        if (tapIn >= 0) {
            tapIn--;
        }
        if (wUp > 0) {
            KeyBinding.setKeyBindState(forward, false);
            if (--wUp == 0) {
                wBack = true;
            }
        } else if (wBack) {
            wBack = false;
            KeyBinding.setKeyBindState(forward, held(forward));
            KeyBinding.setKeyBindState(sprint, true);
            sprintDown = SPRINT_TICKS - 1 + hands.pick("sprint", 1.0, 0, 2);
        } else if (sprintDown > 0) {
            KeyBinding.setKeyBindState(sprint, true);
            if (--sprintDown == 0) {
                KeyBinding.setKeyBindState(sprint, held(sprint));
            }
        }
    }

    /** How long a block is up: only a flash, one tick or two. */
    private int flash() {
        return hands.pick("flash", 1.2, 1, 2);
    }

    /** The ping in ticks, as the tab list has it. */
    private static int pingTicks(Minecraft mc, EntityPlayerSP me) {
        net.minecraft.client.network.NetworkPlayerInfo i = mc.getNetHandler() == null ? null
                : mc.getNetHandler().getPlayerInfo(me.getUniqueID());
        return i == null ? 0 : Math.max(0, Math.min(6, Math.round(i.getResponseTime() / 50f)));
    }

    /** Is somebody near looking your way, and, if asked, just swinging their arm? */
    private static boolean threat(Minecraft mc, EntityPlayerSP me, boolean swinging) {
        for (EntityPlayer p : mc.theWorld.playerEntities) {
            if (p == me || swinging && (!p.isSwingInProgress || p.swingProgressInt > 0) || !wanted(mc, me, p)
                    || me.getDistanceToEntity(p) > SWING_REACH) {
                continue;
            }
            float towards = (float) Math.toDegrees(Math.atan2(me.posZ - p.posZ, me.posX - p.posX)) - 90f;
            if (Math.abs(MathHelper.wrapAngleTo180_float(towards - p.rotationYawHead)) < 60f) {
                return true;
            }
        }
        return false;
    }

    /**
     * Only with a sword, not when you hold right click yourself, and not with a block under
     * the crosshair: right click would open a chest or a door.
     */
    private static boolean canBlock(Minecraft mc, EntityPlayerSP me) {
        ItemStack held = me.getHeldItem();
        MovingObjectPosition at = mc.objectMouseOver;
        return held != null && held.getItem() instanceof ItemSword && !me.isUsingItem()
                && !held(mc.gameSettings.keyBindUseItem.getKeyCode())
                && (at == null || at.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK);
    }

    /**
     * A hit of yours on a player. The block-hit, or the W-tap while you run, which gives the next one sprint
     * knockback, waits until the server says this one counted: most clicks land in the half
     * second where they cannot be hurt, and a tap on one of those has W up at the wrong time.
     */
    @SubscribeEvent
    public void onAttack(AttackEntityEvent e) {
        Minecraft mc = Minecraft.getMinecraft();
        CelleConfig c = cfg();
        if (c == null || !c.aimAssistEnabled || e.entityPlayer != mc.thePlayer || !(e.target instanceof EntityPlayer)) {
            return;
        }
        boolean running = mc.thePlayer.isSprinting() && held(mc.gameSettings.keyBindForward.getKeyCode());
        if (!(c.aimAssistWTap && running || c.aimAssistBlockHit && canBlock(mc, mc.thePlayer))
                || !allowed(mc, mc.thePlayer)) {
            return;
        }
        ranAtHit = running;
        if (struck != e.target) {
            struck = (EntityPlayer) e.target;
            hurtBefore = struck.hurtResistantTime;
        }
        sinceStruck = 0;
    }

    private boolean allowed(Minecraft mc, EntityPlayerSP me) {
        CelleConfig c = cfg();
        if (c == null || !c.aimAssistEnabled || mc.currentScreen != null || me.getHealth() <= 0f || me.isSpectator()) {
            return false;
        }
        // These turn the camera themselves.
        if (c.autoMineEnabled || c.farmBotEnabled || AutoFollow.isActive() || PathWalker.isActive()
                || Freecam.INSTANCE.isActive()) {
            return false;
        }
        if (c.aimAssistWeaponOnly) {
            ItemStack held = me.getHeldItem();
            if (held == null || !(held.getItem() instanceof ItemSword || held.getItem() instanceof ItemAxe)) {
                return false;
            }
        }
        return !c.aimAssistOnlyClicking || System.currentTimeMillis() - lastClick < 450;
    }

    private static boolean wanted(Minecraft mc, EntityPlayerSP me, EntityLivingBase e) {
        CelleConfig c = cfg();
        if (e.isDead || e.getHealth() <= 0f || e instanceof EntityArmorStand || e.isInvisible()) {
            return false;
        }
        if (!(e instanceof EntityPlayer)) {
            return c.aimAssistMobs && e instanceof IMob;
        }
        EntityPlayer p = (EntityPlayer) e;
        if (!c.aimAssistPlayers || p.isSpectator()) {
            return false;
        }
        return PlayerEsp.relationOf(mc, p) != PlayerEsp.REL_BANDE;
    }

    /** Degrees from the crosshair to the nearest part of them, or -1 if they do not count. */
    private static float angle(EntityPlayerSP me, EntityLivingBase e, Vec3 eye, Vec3 look, float cone) {
        Vec3 at = nearest(e.getEntityBoundingBox().expand(-0.05, -0.05, -0.05), eye, look);
        if (eye.distanceTo(at) > cfg().aimAssistRange
                || (!cfg().aimAssistThroughWalls && !me.canEntityBeSeen(e))) {
            return -1f;
        }
        Vec3 to = at.subtract(eye).normalize();
        float a = (float) Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, to.dotProduct(look)))));
        return a <= cone ? a : -1f;
    }

    // ------------------------------------------------------------ the pull

    @SubscribeEvent
    public void onFrame(TickEvent.RenderTickEvent e) {
        if (e.phase != TickEvent.Phase.START) {
            return;
        }
        long nano = System.nanoTime();
        float dt = Math.min(0.05f, (nano - lastFrame) / 1e9f);
        lastFrame = nano;
        Minecraft mc = Minecraft.getMinecraft();
        EntityPlayerSP me = mc.thePlayer;
        if (me == null || cfg() == null || !cfg().aimAssistEnabled) {
            lastYaw = Float.NaN;
            return;
        }
        long now = System.currentTimeMillis();
        if (held(mc.gameSettings.keyBindAttack.getKeyCode())) {
            lastClick = now;
        }
        EntityLivingBase t = target;
        if (t == null || t.isDead || mc.currentScreen != null) {
            lastYaw = Float.NaN;
            followed = null;
            return;
        }

        // What the mouse has done since the last frame.
        float userYaw = Float.isNaN(lastYaw) ? 0f : MathHelper.wrapAngleTo180_float(me.rotationYaw - lastYaw);
        float userPitch = Float.isNaN(lastYaw) ? 0f : me.rotationPitch - lastPitch;

        float pt = e.renderTickTime;
        AxisAlignedBB box = t.getEntityBoundingBox().offset(
                (t.lastTickPosX - t.posX) * (1f - pt),
                (t.lastTickPosY - t.posY) * (1f - pt),
                (t.lastTickPosZ - t.posZ) * (1f - pt));
        Vec3 eye = me.getPositionEyes(pt);
        Vec3 look = direction(me.rotationYaw, me.rotationPitch);

        // How they moved across the view since the last frame.
        float[] mid = angles(eye, new Vec3((box.minX + box.maxX) / 2, (box.minY + box.maxY) / 2, (box.minZ + box.maxZ) / 2));
        float followYaw = followed == t ? MathHelper.wrapAngleTo180_float(mid[0] - followedYaw) : 0f;
        float followPitch = followed == t ? mid[1] - followedPitch : 0f;
        followed = t;
        followedYaw = mid[0];
        followedPitch = mid[1];

        boolean onThem = box.calculateIntercept(eye, eye.addVector(look.xCoord * 8, look.yCoord * 8, look.zCoord * 8)) != null;
        double w = box.maxX - box.minX, h = box.maxY - box.minY;
        double inX = onThem ? w * 0.32 : Math.min(0.12, w * 0.25), inY = onThem ? h * 0.3 : Math.min(0.25, h * 0.2);
        float[] want = angles(eye, nearest(box.expand(-inX, -inY, -inX), eye, look));
        float errYaw = MathHelper.wrapAngleTo180_float(want[0] - me.rotationYaw);
        float errPitch = want[1] - me.rotationPitch;

        // Flicked away from them: hands off for a moment.
        float moved = MathHelper.sqrt_float(userYaw * userYaw + userPitch * userPitch);
        float err = MathHelper.sqrt_float(errYaw * errYaw + errPitch * errPitch);
        float towards = moved < 0.001f || err < 0.001f ? 0f : (userYaw * errYaw + userPitch * errPitch) / (moved * err);
        if (!onThem && moved > 40f * dt && towards < -0.5f) {
            letGoUntil = now + 280;
        }
        if (now >= letGoUntil) {
            float strength = cfg().aimAssistStrength / 100f;
            float share = 1f - (float) Math.exp(-dt * (2f + 14f * strength) * (onThem ? 0.35f : 1f));
            float most = (60f + 340f * strength) * dt;
            float stick = onThem || err < 8f ? 0.35f + 0.6f * strength : 0f;
            float yaw = clamp(errYaw * share + followYaw * stick, most);
            float pitch = cfg().aimAssistVertical ? clamp(errPitch * share * 0.7f + followPitch * stick, most) : 0f;
            me.setAngles(yaw / 0.15f, -pitch / 0.15f); // the game's own way to turn the camera, in its units
        }
        lastYaw = me.rotationYaw;
        lastPitch = me.rotationPitch;
    }

    // ------------------------------------------------------------ what it shows

    /**
     * The ring on the ground at the reach it locks on at, and who it is on,
     * drawn as a figure through walls. The ring turns green while it is on
     * somebody, so you can see when it will pull before it does.
     */
    @SubscribeEvent(priority = net.minecraftforge.fml.common.eventhandler.EventPriority.LOWEST)
    public void onRenderWorld(net.minecraftforge.client.event.RenderWorldLastEvent e) {
        Minecraft mc = Minecraft.getMinecraft();
        CelleConfig c = cfg();
        EntityPlayerSP me = mc.thePlayer;
        if (c == null || !c.aimAssistEnabled || me == null || mc.theWorld == null || mc.gameSettings.hideGUI) {
            return;
        }
        float pt = e.partialTicks;
        Entity view = MassiveOsFreakyAddons.renderViewer();
        double cx = view.lastTickPosX + (view.posX - view.lastTickPosX) * pt;
        double cy = view.lastTickPosY + (view.posY - view.lastTickPosY) * pt;
        double cz = view.lastTickPosZ + (view.posZ - view.lastTickPosZ) * pt;

        EntityLivingBase t = target;
        if (c.aimAssistRing) {
            double feet = me.lastTickPosY + (me.posY - me.lastTickPosY) * pt;
            double ground = me.onGround ? feet : groundUnder(mc, me, feet);
            if (!Double.isNaN(ground)) {
                circle(me.lastTickPosX + (me.posX - me.lastTickPosX) * pt - cx,
                        ground - cy + 0.02,
                        me.lastTickPosZ + (me.posZ - me.lastTickPosZ) * pt - cz,
                        horizontalReach(me, c.aimAssistRange), t != null);
            }
        }
        // Last, because the outline leaves the depth buffer as it needs it.
        if (c.aimAssistMark > 0 && !markBroken && t instanceof EntityPlayer && !t.isDead && mc.currentScreen == null) {
            double x = t.lastTickPosX + (t.posX - t.lastTickPosX) * pt - cx;
            double y = t.lastTickPosY + (t.posY - t.lastTickPosY) * pt - cy;
            double z = t.lastTickPosZ + (t.posZ - t.lastTickPosZ) * pt - cz;
            try {
                Img own = Marks.live.picture(Mark.AIM_MARK, Marks.Slot.PICTURE);
                if (own != null) {
                    over(mc, own, x, y + t.height + 0.75, z);
                } else if (c.aimAssistMark == 1) {
                    EspModels.drawStill(mc, (EntityPlayer) t, x, y, z, pt);
                    // drawStill leaves textures and depth off, the way the Spiller
                    // Logger wants them. Left so here, the hand and the hotbar
                    // were drawn with no texture: white, the moment it locked on.
                    net.minecraft.client.renderer.GlStateManager.enableTexture2D();
                    net.minecraft.client.renderer.GlStateManager.enableDepth();
                    net.minecraft.client.renderer.GlStateManager.depthMask(true);
                    net.minecraft.client.renderer.GlStateManager.disableBlend();
                    net.minecraft.client.renderer.GlStateManager.color(1f, 1f, 1f, 1f);
                } else {
                    int rgb = ThemeKey.AIM_MARK.get();
                    if (c.aimAssistMark == 3) {
                        // Twice a second from red to white and back.
                        float k = 0.5f + 0.5f * (float) Math.sin(System.currentTimeMillis() / 1000.0 * Math.PI * 4);
                        rgb = Style.mix(rgb, ThemeKey.AIM_BLINK.get(), k * 0.8f) & 0xFFFFFF;
                    }
                    EspModels.outline(mc, (EntityPlayer) t, x, y, z, rgb, Marks.size(Mark.AIM_MARK),
                            Marks.live.part(Mark.AIM_MARK, Marks.N.OPACITY), pt);
                }
            } catch (Throwable ex) {
                markBroken = true; // a model this client will not draw: leave it off
                System.err.println("[CelleScanner] Aim Assist mark switched off: " + ex);
            }
        }
    }

    private boolean markBroken;

    /** How far along the ground the reach goes: it is measured from the eyes, to their middle. */
    /**
     * The top of whatever is under the player while they are in the air, so the
     * ring stays on the ground through a jump. NaN with nothing in 8 blocks.
     */
    private static double groundUnder(Minecraft mc, EntityPlayerSP me, double feet) {
        AxisAlignedBB b = me.getEntityBoundingBox();
        AxisAlignedBB below = new AxisAlignedBB(b.minX, feet - 8, b.minZ, b.maxX, feet, b.maxZ);
        double best = Double.NaN;
        for (AxisAlignedBB box : mc.theWorld.getCollidingBoundingBoxes(me, below)) {
            if (box.maxY <= feet + 0.01 && (Double.isNaN(best) || box.maxY > best)) {
                best = box.maxY;
            }
        }
        return best;
    }

    private static double horizontalReach(EntityPlayerSP me, double reach) {
        double drop = me.getEyeHeight() - 0.9;
        return Math.sqrt(Math.max(0.5, reach * reach - drop * drop));
    }

    /** A picture of one's own over whoever it is. */
    private static void over(Minecraft mc, Img own, double x, double y, double z) {
        float size = Marks.size(Mark.AIM_MARK), h = 0.5f * size, w = h * own.w / own.h;
        Esp.begin();
        net.minecraft.client.renderer.GlStateManager.enableTexture2D();
        net.minecraft.client.renderer.GlStateManager.pushMatrix();
        net.minecraft.client.renderer.GlStateManager.translate(x, y, z);
        net.minecraft.client.renderer.GlStateManager.rotate(-mc.getRenderManager().playerViewY, 0f, 1f, 0f);
        net.minecraft.client.renderer.GlStateManager.rotate(mc.getRenderManager().playerViewX, 1f, 0f, 0f);
        net.minecraft.client.renderer.GlStateManager.scale(-1f, -1f, 1f);
        StrokesGl.flat(own, -w / 2, -h, w, h, Marks.plate(Mark.AIM_MARK, -1));
        net.minecraft.client.renderer.GlStateManager.popMatrix();
        Esp.end();
    }

    private static void circle(double x, double y, double z, double r, boolean locked) {
        if (!Marks.live.own(Mark.AIM_RING)) {
            ring(x, y, z, r, locked);
            return;
        }
        StrokesGl gl = new StrokesGl();
        gl.pen.ring(Mark.AIM_RING, x, y, z, r, (locked ? ThemeKey.AIM_LOCKED : ThemeKey.AIM_RING).get(), 2);
        gl.flush();
    }

    private static void ring(double x, double y, double z, double r, boolean locked) {
        net.minecraft.client.renderer.GlStateManager.pushMatrix();
        try {
            net.minecraft.client.renderer.GlStateManager.disableTexture2D();
            net.minecraft.client.renderer.GlStateManager.disableLighting();
            net.minecraft.client.renderer.GlStateManager.disableCull();
            net.minecraft.client.renderer.GlStateManager.enableBlend();
            net.minecraft.client.renderer.GlStateManager.tryBlendFuncSeparate(
                    org.lwjgl.opengl.GL11.GL_SRC_ALPHA, org.lwjgl.opengl.GL11.GL_ONE_MINUS_SRC_ALPHA, 1, 0);
            net.minecraft.client.renderer.GlStateManager.enableDepth();
            net.minecraft.client.renderer.GlStateManager.depthMask(false);
            org.lwjgl.opengl.GL11.glEnable(org.lwjgl.opengl.GL11.GL_LINE_SMOOTH);
            org.lwjgl.opengl.GL11.glLineWidth(2f);
            if (locked) {
                Style.gl(ThemeKey.AIM_LOCKED.get());
            } else {
                Style.gl(ThemeKey.AIM_RING.get());
            }
            org.lwjgl.opengl.GL11.glBegin(org.lwjgl.opengl.GL11.GL_LINE_LOOP);
            for (int i = 0; i < 72; i++) {
                double a = i * Math.PI * 2 / 72;
                org.lwjgl.opengl.GL11.glVertex3d(x + Math.cos(a) * r, y, z + Math.sin(a) * r);
            }
            org.lwjgl.opengl.GL11.glEnd();
        } finally {
            org.lwjgl.opengl.GL11.glLineWidth(1f);
            org.lwjgl.opengl.GL11.glDisable(org.lwjgl.opengl.GL11.GL_LINE_SMOOTH);
            net.minecraft.client.renderer.GlStateManager.depthMask(true);
            net.minecraft.client.renderer.GlStateManager.enableDepth();
            net.minecraft.client.renderer.GlStateManager.enableTexture2D();
            net.minecraft.client.renderer.GlStateManager.enableCull();
            net.minecraft.client.renderer.GlStateManager.disableBlend();
            net.minecraft.client.renderer.GlStateManager.color(1f, 1f, 1f, 1f);
            net.minecraft.client.renderer.GlStateManager.popMatrix();
        }
    }

    // ------------------------------------------------------------ geometry

    private static boolean held(int key) {
        if (key == 0) {
            return false;
        }
        return key < 0 ? Mouse.isButtonDown(key + 100) : Keyboard.isKeyDown(key);
    }

    /** The point of a box nearest to the line you look along. */
    private static Vec3 nearest(AxisAlignedBB b, Vec3 eye, Vec3 look) {
        double cx = (b.minX + b.maxX) / 2 - eye.xCoord, cy = (b.minY + b.maxY) / 2 - eye.yCoord;
        double cz = (b.minZ + b.maxZ) / 2 - eye.zCoord;
        double t = Math.max(0, cx * look.xCoord + cy * look.yCoord + cz * look.zCoord);
        return new Vec3(
                MathHelper.clamp_double(eye.xCoord + look.xCoord * t, b.minX, b.maxX),
                MathHelper.clamp_double(eye.yCoord + look.yCoord * t, b.minY, b.maxY),
                MathHelper.clamp_double(eye.zCoord + look.zCoord * t, b.minZ, b.maxZ));
    }

    private static float[] angles(Vec3 eye, Vec3 at) {
        double dx = at.xCoord - eye.xCoord, dy = at.yCoord - eye.yCoord, dz = at.zCoord - eye.zCoord;
        return new float[] {(float) Math.toDegrees(Math.atan2(dz, dx)) - 90f,
                (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)))};
    }

    private static Vec3 direction(float yaw, float pitch) {
        double y = Math.toRadians(yaw), p = Math.toRadians(pitch);
        return new Vec3(-Math.sin(y) * Math.cos(p), -Math.sin(p), Math.cos(y) * Math.cos(p));
    }

    private static float clamp(float v, float most) {
        return Math.max(-most, Math.min(most, v));
    }
}
