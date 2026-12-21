package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.Entity;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.BlockPos;
import net.minecraft.util.Vec3;
import net.minecraft.util.MovementInput;
import net.minecraftforge.client.event.GuiOpenEvent;
import net.minecraftforge.client.event.MouseEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.InputEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.relauncher.ReflectionHelper;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import java.lang.reflect.Field;

/**
 * Freecam. The camera comes off the player and flies; the player stands still.
 *
 * <h3>The player is still there</h3>
 *
 * Standing still is not being frozen. The body falls, is knocked back, pushed
 * and teleported like anybody else's, and the server is told where it is the
 * whole time. Only what the keys and the mouse would make it do is gone.
 *
 * The game has a trap here. EntityPlayerSP only reads its input and only sends
 * its position while it is the render view entity. With the camera as the view
 * all the time, the body kept the last "walk forwards" it had read, walked on
 * by itself without telling anyone, and was pulled back by the server when the
 * camera came home. So the camera is the view only while a frame is drawn:
 * it is put in when the frame starts and taken out when it ends, and the game
 * tick never sees anything but the player.
 *
 * The walking keys are stopped by swapping {@code movementInput} for one that
 * reports nothing pressed.
 *
 * <h3>Why the camera is not in the world</h3>
 *
 * The camera is an entity, but it is deliberately never added to the world.
 * A client can add entities to its own world without telling anyone, so adding
 * it would not have leaked either, but not adding it means nothing can tick it,
 * collide with it, or find it in a lookup. It exists only to be a position and
 * a pair of angles for the renderer to read.
 *
 * <h3>Clicking</h3>
 *
 * What the crosshair is on is worked out from the view, so while a frame is
 * drawn it is whatever the camera points at. It is worked out again for the
 * player when the frame is done, and clicks are swallowed besides.
 */
public class Freecam {

    public static final Freecam INSTANCE = new Freecam();

    static final double MAX_SPEED = 10.0;

    private final FreecamFlight flight = new FreecamFlight();
    private long lastFrame;
    private boolean speedChanged;

    private boolean active;
    private CameraEntity camera;

    /**
     * The player's real input handler, kept so it can be put back.
     *
     * Swapping this out is what stops the player walking, and it is better than
     * unpressing keys every tick: an unpressed key is only unpressed until the
     * next keyboard event, and the window between the event and the player's
     * own update is enough for one step to get out.
     */
    private MovementInput realInput;
    /** The player this was switched on for, and where the body was a tick ago. */
    private EntityPlayerSP body;
    private double bodyX, bodyY, bodyZ;

    /** Further than this in one tick is not a blow or a fall. Somebody moved you. */
    private static final double TELEPORT = 8.0;

    static boolean teleported(double dx, double dy, double dz) {
        return dx * dx + dy * dy + dz * dz > TELEPORT * TELEPORT;
    }

    private static Field view;

    /** The plain setter also throws away the screen shaders, and this happens twice a frame. */
    private static void view(Minecraft mc, Entity e) {
        try {
            if (view == null) {
                view = ReflectionHelper.findField(Minecraft.class, "renderViewEntity", "field_175622_Z");
            }
            view.set(mc, e);
        } catch (Throwable t) {
            mc.setRenderViewEntity(e);
        }
    }

    public boolean isActive() {
        return active;
    }

    public void toggle() {
        if (active) {
            disable();
        } else {
            enable();
        }
    }

    public void enable() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null || mc.theWorld == null || active) {
            return;
        }

        /* The one call in this class that can put a packet on the wire, so it
           is worth being exact about.

           It sends C07PacketPlayerDigging ABORT_DESTROY_BLOCK, and only if the
           player was already part way through breaking a block. That is byte
           for byte what vanilla sends when you let go of the mouse, about a
           block the player is stood next to and within reach of, before the
           camera has gone anywhere.

           Leaving it out is the unsafe option: the half-finished dig would stay
           open against a block the player is about to appear to walk away from. */
        if (mc.playerController != null) {
            mc.playerController.resetBlockRemoving();
        }

        camera = new CameraEntity(mc.theWorld);
        camera.copyLocationAndAnglesFrom(mc.thePlayer);
        camera.noClip = true;
        settle();
        flight.stop();
        lastFrame = System.nanoTime();
        // Deliberately NOT added to the world. See the class comment.

        realInput = mc.thePlayer.movementInput;
        // Reports nothing pressed, every tick, so the player reads no input at
        // all and stays exactly where it is.
        mc.thePlayer.movementInput = new Frozen();

        body = mc.thePlayer;
        rememberBody();

        active = true;
        letGo(mc);
        Toasts.show("Freecam", "WASD, mellemrum og shift flyver.", "Musehjulet ændrer farten, ctrl er hurtigt.");
        if (MassiveOsFreakyAddons.config.freecamBots) {
            Toasts.show("Freecam", "Bots kører videre, mens du flyver.");
        }
    }

    /**
     * A button that was down when the camera left would stay down: the game
     * goes by what it last heard, and goes on digging at whatever the camera
     * points at.
     */
    private static void letGo(Minecraft mc) {
        KeyBinding.setKeyBindState(mc.gameSettings.keyBindAttack.getKeyCode(), BotKeys.holds(mc.gameSettings.keyBindAttack));
        KeyBinding.setKeyBindState(mc.gameSettings.keyBindUseItem.getKeyCode(), BotKeys.holds(mc.gameSettings.keyBindUseItem));
    }

    public void disable() {
        Minecraft mc = Minecraft.getMinecraft();
        active = false;
        camera = null;

        if (mc.thePlayer != null) {
            // After a death there is a new player, who has an input handler already.
            if (realInput != null && mc.thePlayer == body) {
                mc.thePlayer.movementInput = realInput;
            }
            if (mc.getRenderViewEntity() != mc.thePlayer) {
                mc.setRenderViewEntity(mc.thePlayer);
            }
        }
        body = null;
        mc.renderChunksMany = true;
        if (speedChanged) {
            speedChanged = false;
            MassiveOsFreakyAddons.config.save();
        }
        realInput = null;
    }

    /* ---------------------------------------------------------------------
       Looking around and flying.

       Both on the render tick rather than the game tick, so the camera moves at
       the frame rate rather than at 20 Hz.

       Reading the mouse here is also what keeps the player's head still.
       LWJGL hands out the movement since the last read and then forgets it, so
       taking it here means vanilla's own read, which happens later in the same
       frame and would have turned the player, gets nothing. The player's
       rotation is part of the position packet, so this is the difference
       between a player stood still and a player stood still looking wildly
       around at things they cannot see.
       --------------------------------------------------------------------- */
    @SubscribeEvent
    public void onRenderTick(TickEvent.RenderTickEvent event) {
        if (!active || camera == null) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null || mc.theWorld == null) {
            return;
        }
        if (event.phase == TickEvent.Phase.END) {
            if (mc.getRenderViewEntity() == camera) {
                view(mc, mc.thePlayer);
                mc.entityRenderer.getMouseOver(1.0F);
            }
            return;
        }

        // Something else took the view. Rather than fight it, stand down: a
        // freecam that is not the camera is just a player who cannot move.
        if (mc.getRenderViewEntity() != mc.thePlayer) {
            disable();
            return;
        }

        long now = System.nanoTime();
        double seconds = Math.min(0.1, (now - lastFrame) / 1e9);
        lastFrame = now;

        boolean steering = mc.currentScreen == null && Mouse.isGrabbed();
        if (steering) {
            float sensitivity = mc.gameSettings.mouseSensitivity * 0.6F + 0.2F;
            float factor = sensitivity * sensitivity * sensitivity * 8.0F * 0.15F;
            camera.rotationYaw += Mouse.getDX() * factor;
            camera.rotationPitch -= Mouse.getDY() * factor * (mc.gameSettings.invertMouse ? -1.0F : 1.0F);
            camera.rotationPitch = Math.max(-90.0F, Math.min(90.0F, camera.rotationPitch));
        }
        fly(mc, steering, seconds);
        settle();
        view(mc, camera);

        // Inside a block the game thinks everything behind it is hidden. Spectators get the same exception.
        mc.renderChunksMany = !mc.theWorld.getBlockState(new BlockPos(camera.posX,
                camera.posY + camera.getEyeHeight(), camera.posZ)).getBlock().isOpaqueCube();
    }

    /** With a window open no key counts, and it glides to a stop. */
    private void fly(Minecraft mc, boolean steering, double seconds) {
        GameSettings gs = mc.gameSettings;
        CelleConfig config = MassiveOsFreakyAddons.config;
        // Read the physical keys, not the key bindings' pressed flags. The
        // bindings are what the player's own movement code reads, and leaving
        // them alone is what keeps this from having to fight with it.
        double forward = !steering ? 0 : axis(gs.keyBindForward, gs.keyBindBack);
        double strafe = !steering ? 0 : axis(gs.keyBindLeft, gs.keyBindRight);
        double up = !steering ? 0 : axis(gs.keyBindJump, gs.keyBindSneak);
        double speed = config.freecamSpeed;
        if (Keyboard.isKeyDown(Keyboard.KEY_LCONTROL) || Keyboard.isKeyDown(Keyboard.KEY_RCONTROL)) {
            speed *= FreecamFlight.FAST;
        }
        flight.step(forward, strafe, up, camera.rotationYaw, camera.rotationPitch, config.freecamFollowLook,
                speed, config.freecamGlide, seconds);
        camera.setPosition(camera.posX + flight.dx, camera.posY + flight.dy, camera.posZ + flight.dz);
    }

    private static double axis(KeyBinding one, KeyBinding other) {
        return (down(one.getKeyCode()) ? 1 : 0) - (down(other.getKeyCode()) ? 1 : 0);
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.START || !active) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();

        // Left the world, died into a respawn, disconnected. Stand down rather
        // than hold a camera pointed at a world that is no longer there.
        if (mc.thePlayer == null || mc.theWorld == null || camera == null || mc.thePlayer != body) {
            disable();
            return;
        }

        // The world round the camera is about to be unloaded, and you want to know.
        if (teleported(body.posX - bodyX, body.posY - bodyY, body.posZ - bodyZ)) {
            disable();
            Toasts.warn("Freecam", "Du blev flyttet, så kameraet er tilbage hos dig.");
            return;
        }
        rememberBody();

        // The player's input handler is ours for as long as this is on. If
        // something else replaced it, put ours back rather than let the player
        // start walking under a camera the user is steering.
        if (!(mc.thePlayer.movementInput instanceof Frozen)) {
            mc.thePlayer.movementInput = new Frozen();
        }
    }

    private void rememberBody() {
        bodyX = body.posX;
        bodyY = body.posY;
        bodyZ = body.posZ;
    }

    /** Also without the camera out, so that nothing a bot held before is remembered into it. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onScreen(GuiOpenEvent event) {
        if (event.gui != null) {
            BotKeys.letGo();
        }
    }

    /** The keys that do something with the body besides walking: drop, the hotbar, and hitting if that is on a key. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onKey(InputEvent.KeyInputEvent event) {
        if (!active) {
            return;
        }
        GameSettings gs = Minecraft.getMinecraft().gameSettings;
        swallow(gs.keyBindDrop);
        swallow(gs.keyBindAttack);
        swallow(gs.keyBindUseItem);
        swallow(gs.keyBindPickBlock);
        for (KeyBinding k : gs.keyBindsHotbar) {
            swallow(k);
        }
    }

    private static void swallow(KeyBinding k) {
        if (down(k.getKeyCode())) {
            KeyBinding.setKeyBindState(k.getKeyCode(), BotKeys.holds(k));
            while (k.isPressed()) {
                // counted presses, which would be used one by one
            }
        }
    }

    /**
     * Where the camera was is where it is.
     *
     * The game draws everything somewhere between an entity's last place and
     * its present one, by how far it is into the tick. This camera is already
     * where it should be for this very frame, so both have to say the same, or
     * the picture shakes. Two sets of fields: the view is read from prevPos and
     * prevRotation, the world's origin from lastTickPos.
     */
    private void settle() {
        camera.lastTickPosX = camera.prevPosX = camera.posX;
        camera.lastTickPosY = camera.prevPosY = camera.posY;
        camera.lastTickPosZ = camera.prevPosZ = camera.posZ;
        camera.prevRotationYaw = camera.rotationYaw;
        camera.prevRotationPitch = camera.rotationPitch;
    }

    private static boolean down(int keyCode) {
        // Mouse buttons are stored as negative key codes. Those are swallowed
        // while this is on, and binding movement to one is not worth the
        // special case, so only real keys count.
        return keyCode > 0 && Keyboard.isKeyDown(keyCode);
    }

    /* ---------------------------------------------------------------------
       Not touching anything.
       --------------------------------------------------------------------- */

    /**
     * Swallows clicks while the camera is out.
     *
     * HIGHEST so it runs before anything else that might act on the click, and
     * before Forge turns it into a key press at all. Cancelling here means the
     * click never reaches the attack or use binding, so the two loops in
     * {@code runTick} that fire off digging and placing never see it.
     *
     * Letting go of a button is passed on, or the game would think it is still
     * down afterwards. The wheel arrives with a button of -1, and sets the speed.
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onMouse(MouseEvent event) {
        if (!active) {
            return;
        }
        if (event.button >= 0) {
            // Pressing does nothing to the body, and letting go must not let go for a bot (eating, say).
            if (event.buttonstate || BotKeys.holds(event.button - 100)) {
                event.setCanceled(true);
            }
        } else if (event.dwheel != 0) {
            event.setCanceled(true);
            CelleConfig c = MassiveOsFreakyAddons.config;
            double step = event.dwheel > 0 ? 0.5 : -0.5;
            c.freecamSpeed = Math.max(0.5, Math.min(MAX_SPEED, Math.round((c.freecamSpeed + step) * 2) / 2.0));
            speedChanged = true;
            Toasts.show("Freecam", "Fart " + c.freecamSpeed);
        }
    }

    /** The hand and the crosshair belong to the player, who is somewhere else. */
    @SubscribeEvent
    public void onHand(RenderHandEvent event) {
        if (active) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public void onOverlay(RenderGameOverlayEvent.Pre event) {
        if (active && event.type == RenderGameOverlayEvent.ElementType.CROSSHAIRS) {
            event.setCanceled(true);
        }
    }

    /**
     * Your own body, standing where you left it. The game only draws it when the
     * view belongs to it, so for that moment it is told that it does.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onBody(RenderPlayerEvent.Pre event) {
        if (active && event.entityPlayer == Minecraft.getMinecraft().thePlayer) {
            RenderManager manager = Minecraft.getMinecraft().getRenderManager();
            manager.livingPlayer = event.entityPlayer;
        }
    }

    @SubscribeEvent
    public void onBodyDone(RenderPlayerEvent.Post event) {
        if (active && camera != null && event.entityPlayer == Minecraft.getMinecraft().thePlayer) {
            Minecraft.getMinecraft().getRenderManager().livingPlayer = camera;
        }
    }

    /**
     * The second lock on the same door.
     *
     * The click swallowing above should mean this never fires, and if the two
     * ever disagree that is worth knowing about rather than trusting. Anything
     * that reaches here while the camera is out is an interaction from a
     * position the server does not think the player is at.
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onInteract(PlayerInteractEvent event) {
        if (active) {
            event.setCanceled(true);
        }
    }

    /**
     * The camera. Deliberately the least capable entity that will do the job.
     *
     * It started out as an {@code EntityOtherPlayerMP}, which was a mistake:
     * that class carries the interpolation fields the client uses to smooth
     * other players between position updates, and their entire purpose is to
     * drag the entity toward a remembered position. A camera has no business
     * owning anything that can move it. This one has no update, no physics and
     * nothing that reads its position but the renderer, so the only thing in
     * the game that can move it is the code above.
     */
    private static final class CameraEntity extends Entity {
        CameraEntity(net.minecraft.world.World world) {
            super(world);
            this.noClip = true;
            // Roughly a standing player's eyes, so switching in and out does
            // not jump the view up or down.
            this.setSize(0.0F, 0.0F);
        }

        @Override
        public float getEyeHeight() {
            return 1.62F;
        }

        /**
         * Vanilla's {@code Entity.getLookVec()} is literally {@code return null}.
         * Only {@code EntityLivingBase} bothers to override it, and a bare
         * Entity is what this is.
         *
         * That null went straight through the render view entity into LabyMod,
         * whose camera reads a look vector off it every tick. The result was a
         * NullPointerException per tick from LabyMod's Flux addon, from the
         * moment freecam came on, and the log spam from that is what eventually
         * stalled the client until the server dropped the connection.
         *
         * The lesson is more general than the one line: anything handed the
         * render view entity assumes it is at least as capable as a player, so
         * the defaults a bare Entity inherits are not safe to leave.
         */
        @Override
        public Vec3 getLookVec() {
            return this.getLook(1.0F);
        }

        /** Nothing ticks this, and if anything ever did, it would do nothing. */
        @Override
        public void onUpdate() {
        }

        @Override
        protected void entityInit() {
        }

        @Override
        protected void readEntityFromNBT(NBTTagCompound tag) {
        }

        @Override
        protected void writeEntityToNBT(NBTTagCompound tag) {
        }
    }

    /**
     * A movement input that is never anything but zero.
     *
     * Its own type rather than a plain {@code MovementInput} so the tick check
     * above can tell ours from the real one, and so a stack trace naming it is
     * self-explanatory.
     */
    /**
     * Nothing the user presses moves the body. With "Bots kører videre" on, what
     * a bot presses still does, also when the user is holding or letting go of the
     * very same key to fly: BotKeys knows which of them are the bot's.
     */
    private static final class Frozen extends MovementInput {
        @Override
        public void updatePlayerMoveState() {
            this.moveStrafe = 0.0F;
            this.moveForward = 0.0F;
            this.jump = false;
            this.sneak = false;
            CelleConfig c = MassiveOsFreakyAddons.config;
            if (c == null || !c.freecamBots) {
                return;
            }
            GameSettings gs = Minecraft.getMinecraft().gameSettings;
            this.moveForward = (bot(gs.keyBindForward) ? 1 : 0) - (bot(gs.keyBindBack) ? 1 : 0);
            this.moveStrafe = (bot(gs.keyBindLeft) ? 1 : 0) - (bot(gs.keyBindRight) ? 1 : 0);
            this.jump = bot(gs.keyBindJump);
            this.sneak = bot(gs.keyBindSneak);
            if (this.sneak) {
                this.moveStrafe *= 0.3F;
                this.moveForward *= 0.3F;
            }
            // Ctrl flies the camera faster. It must not make the body sprint, nor stop a bot that does.
            KeyBinding.setKeyBindState(gs.keyBindSprint.getKeyCode(), bot(gs.keyBindSprint));
        }

        private static boolean bot(KeyBinding k) {
            return BotKeys.holds(k);
        }
    }
}
