package com.otto.cellescanner;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

/**
 * What the Lite edition has in it: seven things, each with an on/off and a
 * few settings. Auto Mine has the most and comes first: it is what the
 * edition is for. This is the whole list. The window (LiteUi) is drawn from
 * it and knows nothing about any one feature, so adding an eighth is one more
 * entry here.
 *
 * Every setting reads and writes the same config the full mod uses, through
 * the same actions its screens call, so a config made by one edition is the
 * config of the other.
 */
public final class LiteFeatures {

    /** Something on a feature's page that can be clicked. */
    public abstract static class Control {
        public final String label;
        /** One line for the status bar: what this does, in plain words. */
        public final String hint;

        Control(String label, String hint) {
            this.label = label;
            this.hint = hint;
        }
    }

    /** A box that is ticked or not. */
    public static final class Check extends Control {
        private final BooleanSupplier on;
        private final Runnable flip;

        Check(String label, String hint, BooleanSupplier on, Runnable flip) {
            super(label, hint);
            this.on = on;
            this.flip = flip;
        }

        public boolean on() {
            return on.getAsBoolean();
        }

        public void flip() {
            flip.run();
        }
    }

    /** A value with an arrow either side of it. */
    public static final class Step extends Control {
        private final Supplier<String> value;
        private final IntConsumer move;

        Step(String label, String hint, Supplier<String> value, IntConsumer move) {
            super(label, hint);
            this.value = value;
            this.move = move;
        }

        public String value() {
            return value.get();
        }

        public void move(int dir) {
            move.accept(dir);
        }
    }

    /** A button. {@code done} says whether what it sets has been set, or is null where that makes no sense. */
    public static final class Push extends Control {
        private final Runnable press;
        private final BooleanSupplier done;
        /** Pressing it needs the window out of the way: the next click is on a block in the world. */
        public final boolean closes;

        Push(String label, String hint, Runnable press, BooleanSupplier done, boolean closes) {
            super(label, hint);
            this.press = press;
            this.done = done;
            this.closes = closes;
        }

        public void press() {
            press.run();
        }

        public boolean tracksDone() {
            return done != null;
        }

        public boolean done() {
            return done != null && done.getAsBoolean();
        }
    }

    /** One page of a feature's settings. A feature with a single page shows no tabs. */
    public static final class Tab {
        public final String name;
        public final List<Control> controls = new ArrayList<Control>();

        Tab(String name) {
            this.name = name;
        }
    }

    /**
     * Not something to click: a key to a set of colours, each as a small block
     * outlined the way it is in the world, with a word beside it.
     */
    public static final class Key extends Control {
        /** The colour of the edge under every line, then a colour for each word in {@code words}. */
        private final Supplier<int[]> colours;
        public final String[] words;

        Key(String hint, String[] words, Supplier<int[]> colours) {
            super("", hint);
            this.words = words;
            this.colours = colours;
        }

        public int[] colours() {
            return colours.get();
        }
    }

    public static final class Feature {
        public final String name;
        public final String blurb;
        public final int icon;
        public final Check power;
        public final List<Tab> tabs = new ArrayList<Tab>();
        /** What the button that switches it says: to switch it on, and to switch it off. */
        public String onLabel = "Slå til", offLabel = "Slå fra";
        /** What it is doing right now in a few words, for a feature that does more than be on or off. */
        public Supplier<String> status;
        /** Numbers worth seeing at a glance: a label, its value, the next label, its value. */
        public Supplier<String[]> stats;
        /** How far through its job it is, from 0 to 1, for a feature whose job has an end. */
        public Supplier<Float> progress;

        Feature(String name, String blurb, int icon, BooleanSupplier on, Runnable flip) {
            this.name = name;
            this.blurb = blurb;
            this.icon = icon;
            this.power = new Check(name, blurb, on, flip);
        }

        /** Start a new page of settings. What is added next goes on it. */
        Feature tab(String tabName) {
            tabs.add(new Tab(tabName));
            return this;
        }

        Feature with(Control c) {
            if (tabs.isEmpty()) {
                tabs.add(new Tab(""));
            }
            tabs.get(tabs.size() - 1).controls.add(c);
            return this;
        }

        Feature labels(String on, String off) {
            this.onLabel = on;
            this.offLabel = off;
            return this;
        }

        Feature status(Supplier<String> s) {
            this.status = s;
            return this;
        }

        Feature stats(Supplier<String[]> s) {
            this.stats = s;
            return this;
        }

        Feature progress(Supplier<Float> p) {
            this.progress = p;
            return this;
        }

        /** Nothing to set: the room goes to the picture. */
        public boolean plain() {
            return tabs.isEmpty();
        }

        public List<Control> controls(int tab) {
            if (tabs.isEmpty()) {
                return new ArrayList<Control>();
            }
            return tabs.get(Math.max(0, Math.min(tabs.size() - 1, tab))).controls;
        }
    }

    private static List<Feature> features;

    private LiteFeatures() {
    }

    private static CelleConfig cfg() {
        return MassiveOsFreakyAddons.config;
    }

    private static void save(Runnable change) {
        change.run();
        cfg().save();
    }

    public static List<Feature> all() {
        if (features == null) {
            features = build();
        }
        return features;
    }

    private static List<Feature> build() {
        List<Feature> list = new ArrayList<Feature>();

        // Auto Mine first, and with all of its settings: it is what the Lite
        // edition is for. Six short pages rather than one long one.
        list.add(new Feature("Auto Mine", "Miner minen lag for lag, helt selv.",
                LiteIcons.PICKAXE, () -> cfg().autoMineEnabled, CelleActions::toggleAutoMine)
                .labels("Start", "Stop")
                .status(AutoMine::statusLine)
                .stats(LiteFeatures::mineStats)
                .progress(AutoMine::progress)

                .tab("Mine")
                .with(new Step("Mine", "Hvilken mine botten arbejder i. Hver mine husker sine egne steder.",
                        () -> cfg().activeMineProfile().displayName(), LiteFeatures::switchMine))
                .with(new Push("Område", "Luk og højreklik to modsatte hjørner af minen.",
                        AutoMine::beginSetArea, () -> cfg().activeMineProfile().areaSet, true))
                .with(new Push("Ryd område", "Glem området og brug den indbyggede mine igen.",
                        LiteFeatures::clearArea, null, false))
                .with(new Push("Hakke-skilt", "Luk og højreklik skiltet hvor botten køber en ny hakke.",
                        () -> AutoMine.beginPick(AutoMine.PICK_SHOP, "skiltet hvor du køber pikaxe"),
                        () -> cfg().activeMineProfile().shopSet, true))
                .with(new Push("Skraldespand", "Luk og højreklik skraldespanden hvor skrald smides ud.",
                        () -> AutoMine.beginPick(AutoMine.PICK_DEPOSIT, "skraldespanden"),
                        () -> cfg().activeMineProfile().depositSet, true))
                .with(new Push("Jern-sted", "Luk og højreklik stedet hvor jernet afleveres.",
                        () -> AutoMine.beginPick(AutoMine.PICK_IRON, "stedet hvor jern afleveres"),
                        () -> cfg().activeMineProfile().ironSet, true))

                .tab("Jern")
                .with(new Check("Saml mit jern op", "Går hen efter det jern botten selv har slået løs.",
                        () -> on(cfg().autoMineCollectDrops, true),
                        () -> save(() -> cfg().autoMineCollectDrops = !on(cfg().autoMineCollectDrops, true))))
                .with(new Check("Tag også løst jern", "Jern der ligger i minen uden nogen i nærheden bliver også samlet op.",
                        () -> on(cfg().autoMineCollectLoose, false),
                        () -> save(() -> cfg().autoMineCollectLoose = !on(cfg().autoMineCollectLoose, false))))
                .with(new Check("Smid skrald ud undervejs", "Cobblestone, sandstone og lapis ryger ud af tasken med det samme.",
                        () -> cfg().autoTrashEnabled,
                        () -> save(() -> cfg().autoTrashEnabled = !cfg().autoTrashEnabled)))

                .tab("Grav")
                .with(new Step("Afstand til blokken", "Hvor tæt botten går på blokken før den graver. 2.7 er normalt.",
                        () -> String.format("%.1f", cfg().autoMineApproachDist),
                        d -> save(() -> cfg().autoMineApproachDist = step(cfg().autoMineApproachDist, d * 0.2, 1.5, 4.0))))
                .with(new Step("Rækkevidde", "Hvor langt væk den kan nå en blok. Højst 4.5, som er det lovlige.",
                        () -> String.format("%.1f", cfg().autoMineReach),
                        d -> save(() -> cfg().autoMineReach = step(cfg().autoMineReach, d * 0.1, 3.0, 4.5))))
                .with(new Check("Grav op af huller", "Falder botten i et hul, graver den en trappe op igen.",
                        () -> on(cfg().autoMineSmartScaffold, true),
                        () -> save(() -> cfg().autoMineSmartScaffold = !on(cfg().autoMineSmartScaffold, true))))
                .with(new Check("Crazy mode", "Løber og drejer så hurtigt den kan. Ligner ikke et menneske.",
                        () -> cfg().autoMineCrazy,
                        () -> save(() -> cfg().autoMineCrazy = !cfg().autoMineCrazy)))

                .tab("Hakke")
                .with(new Step("Skift hakke", "Hvornår der skiftes til en ny hakke: når den knækker, eller før.",
                        () -> {
                            int p = cfg().autoMinePickaxeMinPercent == null ? 0 : cfg().autoMinePickaxeMinPercent;
                            return p == 0 ? "når den knækker" : "ved " + p + "% tilbage";
                        },
                        d -> save(() -> {
                            int p = cfg().autoMinePickaxeMinPercent == null ? 0 : cfg().autoMinePickaxeMinPercent;
                            cfg().autoMinePickaxeMinPercent = Math.max(0, Math.min(90, p + d * 5));
                        })))
                .with(pickaxe("Træ", () -> cfg().autoMineUseWooden, v -> cfg().autoMineUseWooden = v))
                .with(pickaxe("Sten", () -> cfg().autoMineUseStone, v -> cfg().autoMineUseStone = v))
                .with(pickaxe("Jern", () -> cfg().autoMineUseIron, v -> cfg().autoMineUseIron = v))
                .with(pickaxe("Guld", () -> cfg().autoMineUseGolden, v -> cfg().autoMineUseGolden = v))
                .with(pickaxe("Diamant", () -> cfg().autoMineUseDiamond, v -> cfg().autoMineUseDiamond = v))

                .tab("Staff")
                .with(new Step("Når staff er tæt på", "Hvad der sker når en fra staff kommer inden for 8 blokke.",
                        LiteFeatures::staffMode, LiteFeatures::stepStaff))
                .with(new Check("Menneskelige pauser", "En lille pause mellem blokkene, aldrig lige lang.",
                        () -> on(cfg().autoMineHumanizedDelays, true),
                        () -> save(() -> cfg().autoMineHumanizedDelays = !on(cfg().autoMineHumanizedDelays, true))))
                .with(new Check("Naturligt sigte", "Sigtet driver en smule, som en hånd på en mus gør.",
                        () -> on(cfg().autoMineAimJitter, true),
                        () -> save(() -> cfg().autoMineAimJitter = !on(cfg().autoMineAimJitter, true))))

                .tab("Omrids")
                .with(new Step("Vis", "Hvad botten tegner i verden: minen, ruten, blokken og jernet.",
                        () -> OUTLINES[outline()],
                        d -> save(() -> cfg().autoMineOutline = wrap(outline() + d, OUTLINES.length))))
                .with(new Step("Farver", "Farverne det tegnes med.",
                        () -> MineOverlay.theme(cfg().autoMineOutlineTheme).name,
                        d -> save(() -> cfg().autoMineOutlineTheme = wrap(
                                (cfg().autoMineOutlineTheme == null ? 0 : cfg().autoMineOutlineTheme) + d,
                                MineOverlay.THEMES.length))))
                .with(new Key("Sådan ser de valgte farver ud i minen.",
                        new String[] {"Minen", "Blokken", "Graver", "Jern", "Ruten", "Opgivet"},
                        () -> {
                            MineOverlay.Colours t = MineOverlay.theme(cfg().autoMineOutlineTheme);
                            return new int[] {0x16151C, t.area, t.goal, t.dig, t.iron, t.path, t.warn};
                        })));

        list.add(new Feature("Fast Mine", "Graver med, mens du selv graver.",
                LiteIcons.FAST, () -> cfg().fastMineEnabled,
                () -> save(() -> cfg().fastMineEnabled = !cfg().fastMineEnabled)));

        list.add(new Feature("Celle Scanner", "Viser hvornår celler bliver ledige.",
                LiteIcons.SCANNER, () -> cfg().enabled, CelleActions::toggleEnabled)
                .with(new Check("Alarm når en celle er ledig", "Lyd og besked når en celle du følger løber ud.",
                        () -> cfg().notify, CelleActions::toggleNotify))
                .with(new Check("Vis celler gennem vægge", "Tegner en kasse om hvert celle-skilt, også bag vægge.",
                        () -> cfg().espEnabled, CelleActions::toggleEsp))
                .with(new Step("Fra", "Vis kun celler med mindst så mange timer tilbage.",
                        () -> cfg().minHours + " t", d -> CelleActions.adjustMinHours(d)))
                .with(new Step("Til", "Vis kun celler med højst så mange timer tilbage.",
                        () -> cfg().maxHours + " t", d -> CelleActions.adjustMaxHours(d)))
                .with(new Push("Glem alle celler", "Tømmer listen over scannede celler og starter forfra.",
                        CelleActions::clearCache, null, false))
                .with(new Push("Flyt listen", "Luk og træk listen over celler hen hvor du vil have den.",
                        CelleActions::openMover, null, true)));

        list.add(new Feature("Auto Fish", "Fisker selv i en fiske-zone.",
                LiteIcons.FISH, () -> cfg().autoFishEnabled,
                () -> save(() -> cfg().autoFishEnabled = !cfg().autoFishEnabled)));

        list.add(new Feature("Auto Crate", "Åbner dine kasser en efter en.",
                LiteIcons.CRATE, () -> cfg().autoCrateEnabled,
                () -> save(() -> cfg().autoCrateEnabled = !cfg().autoCrateEnabled)));

        list.add(new Feature("Farm Bot", "Høster og planter igen.",
                LiteIcons.SPROUT, () -> cfg().farmBotEnabled,
                () -> save(() -> cfg().farmBotEnabled = !cfg().farmBotEnabled)));

        list.add(new Feature("Anti AFK", "Rører på sig, så du ikke bliver smidt af.",
                LiteIcons.CLOCK, () -> cfg().antiAfkEnabled, CelleActions::toggleAntiAfk)
                .with(new Step("Hvert", "Hvor længe der går mellem hver bevægelse.",
                        () -> cfg().antiAfkIntervalSeconds + " s", d -> CelleActions.adjustAntiAfkInterval(d * 5)))
                .with(new Check("Slå med hånden", "Et slag i luften.",
                        () -> cfg().antiAfkSwing, CelleActions::toggleAntiAfkSwing))
                .with(new Check("Kig frem og tilbage", "Drejer hovedet lidt og tilbage igen.",
                        () -> cfg().antiAfkRotate, CelleActions::toggleAntiAfkRotate))
                .with(new Check("Hop", "Et enkelt hop.",
                        () -> cfg().antiAfkJump, CelleActions::toggleAntiAfkJump))
                .with(new Check("Skridt til siden", "Et skridt til siden og tilbage.",
                        () -> cfg().antiAfkStrafe, CelleActions::toggleAntiAfkStrafe)));

        return list;
    }

    private static final String[] OUTLINES = {"Alt", "Blok og jern", "Intet"};

    private static int outline() {
        Integer o = cfg().autoMineOutline;
        return o == null ? 0 : Math.max(0, Math.min(OUTLINES.length - 1, o));
    }

    private static int wrap(int v, int n) {
        return ((v % n) + n) % n;
    }

    /** One step along, kept to one decimal and inside its limits. */
    private static double step(double v, double by, double lo, double hi) {
        double r = Math.round((v + by) * 10.0) / 10.0;
        return Math.max(lo, Math.min(hi, r));
    }

    private static boolean on(Boolean b, boolean fallback) {
        return b == null ? fallback : b;
    }

    /** A tick box for one kind of pickaxe the bot may use. */
    private static Check pickaxe(String kind, Supplier<Boolean> get, java.util.function.Consumer<Boolean> set) {
        return new Check(kind, "Må botten bruge en hakke af " + kind.toLowerCase() + "?",
                () -> Boolean.TRUE.equals(get.get()),
                () -> save(() -> set.accept(!Boolean.TRUE.equals(get.get()))));
    }

    private static String[] mineStats() {
        int pick = AutoMine.pickaxeLeft();
        return new String[] {"Blokke", String.valueOf(AutoMine.blocksBroken()),
                "Jern", String.valueOf(AutoMine.ironInBag()),
                "Hakke", pick < 0 ? "ingen" : pick + "%",
                "Tid", AutoMine.minutesRunning() + " min"};
    }

    // Staff: a warning, a warning and logging off, or nothing. The two settings
    // behind it are kept as the full mod keeps them.
    private static String staffMode() {
        boolean alert = on(cfg().autoMineStaffAlert, true);
        boolean leave = on(cfg().autoMineStaffDisconnect, false);
        return leave ? "Log af" : (alert ? "Advarsel" : "Ingenting");
    }

    private static void stepStaff(int dir) {
        String[] order = {"Advarsel", "Log af", "Ingenting"};
        int at = 0;
        for (int i = 0; i < order.length; i++) {
            if (order[i].equals(staffMode())) {
                at = i;
            }
        }
        int next = wrap(at + dir, order.length);
        cfg().autoMineStaffAlert = next != 2;
        cfg().autoMineStaffDisconnect = next == 1;
        cfg().save();
    }

    private static void clearArea() {
        cfg().activeMineProfile().areaSet = false;
        cfg().mineAreaSet = false;
        cfg().save();
        AutoMine.invalidatePlan();
    }

    /** Next or previous mine. One step past the last makes a new, empty one. */
    private static void switchMine(int dir) {
        CelleConfig c = cfg();
        int next = c.mineProfileIndex + dir;
        if (next < 0) {
            next = c.mineProfiles.size() - 1;
        } else if (next >= c.mineProfiles.size()) {
            MineProfile last = c.mineProfiles.get(c.mineProfiles.size() - 1);
            if (last.areaSet) {
                // Only when the last one is in use: stepping on from an empty mine
                // goes back to the first, or the list would fill up with blanks.
                c.mineProfiles.add(new MineProfile("Mine " + (c.mineProfiles.size() + 1)));
            } else {
                next = 0;
            }
        }
        c.mineProfileIndex = next;
        c.save();
        AutoMine.invalidatePlan();
    }
}
