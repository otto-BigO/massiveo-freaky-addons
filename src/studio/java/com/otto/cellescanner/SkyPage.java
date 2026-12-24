package com.otto.cellescanner;

import java.util.function.Consumer;

/** The sky in the Studio: what is seen of it where the canvas is, and everything that can be changed on the right. */
final class SkyPage {

    static final String[] TIMES = {"Dag", "Aften", "Nat"};
    private static final int[] AT = {3000, 12700, 18000};
    private static final String[] KINDS = {"Minecraft", "Farver", "Foto", "360-foto", "6 sider"};
    private static final String[] HOURS = {"Serverens", "Morgen", "Dag", "Aften", "Nat"};

    private final StudioUi ui;
    private final SkyView view = new SkyView();
    final Turn turn = new Turn(0f, 22f, 89f);
    private int time;

    SkyPage(StudioUi ui) {
        this.ui = ui;
    }

    private Sky sky() {
        return ui.theme().sky;
    }

    private void put(String step, Sky s) {
        ui.step(step);
        ui.theme().sky = s;
        ui.save();
    }

    // ---- what is seen

    /** @param held while it is being turned */
    void draw(HubCanvas c, Box v, boolean held) {
        turn.step(ui.clock(), held, ui.soft());
        int always = sky().get(Sky.N.TIME);
        if (ui.scene() != null) {
            ui.scene().sky(v, sky(), always > 0 ? Sky.HOURS[always] : AT[time], turn.atYaw, turn.atPitch);
            return;
        }
        Img i = view.get(sky(), Math.max(1, v.w), Math.max(1, v.h), turn.atYaw, turn.atPitch, AT[time]);
        c.image(i, 0, 0, i.w, i.h, v.x, v.y, v.w, v.h, -1);
    }

    StudioUi.Hold around(int x, int y, int h) {
        float yaw0 = turn.atYaw, pitch0 = turn.atPitch, each = 70f / Math.max(1, h);
        return new StudioUi.Hold() {
            @Override
            void move(int mx, int my) {
                turn.to(yaw0 - (mx - x) * each, pitch0 + (my - y) * each);
            }
        };
    }

    /** What time it is out there. */
    String time() {
        int always = sky().get(Sky.N.TIME);
        return always > 0 ? HOURS[always] : TIMES[time];
    }

    void nextTime() {
        time = (time + 1) % TIMES.length;
    }

    private void night(boolean on) {
        time = on ? 2 : time == 2 ? 0 : time;
    }

    /** Turns to where the sun or the moon is. */
    private void turnTo(boolean moon) {
        if (moon) {
            night(true);
        } else if (time == 2) {
            time = 0;
        }
        int always = sky().get(Sky.N.TIME);
        double[] b = SkyView.look(sky(), always > 0 ? Sky.HOURS[always] : AT[time]).body(moon)[0];
        if (b[1] > -0.1) {
            turn.go(b[0] > 0 ? 90f : 270f, (float) Math.max(-10, Math.toDegrees(Math.asin(Math.min(1, b[1])))));
        }
    }

    // ---- what can be changed

    void settings() {
        Sky s = sky();
        ui.heading(StudioNames.of(Surface.SKY));
        ui.choice(Lang.t("Himmel"), KINDS[s.kind.ordinal()], s.kind != Sky.Kind.NORMAL,
                () -> put(null, sky().with(Sky.Kind.values()[(sky().kind.ordinal() + 1) % KINDS.length])), () -> put(null, sky().with(Sky.Kind.NORMAL)));
        switch (s.kind) {
            case COLOURS:
                colour("Øverst", Sky.Colour.TOP, false);
                colour("Horisont", Sky.Colour.EDGE, false);
                colour("Under", Sky.Colour.UNDER, false);
                colour("Nat, øverst", Sky.Colour.NIGHT_TOP, true);
                colour("Nat, horisont", Sky.Colour.NIGHT_EDGE, true);
                break;
            case PHOTO:
            case AROUND:
                slot("Foto", Sky.Slot.DAY);
                slot("Foto om natten", Sky.Slot.NIGHT);
                if (s.kind == Sky.Kind.PHOTO) {
                    number("Gange rundt", Sky.N.TIMES, () -> { });
                }
                turning();
                ui.loose(Sky.Slot.DAY.most, f -> picture(Sky.Slot.DAY, f));
                break;
            case SIDES:
                slot("Nord", Sky.Slot.NORTH);
                slot("Øst", Sky.Slot.EAST);
                slot("Syd", Sky.Slot.SOUTH);
                slot("Vest", Sky.Slot.WEST);
                slot("Op", Sky.Slot.UP);
                slot("Ned", Sky.Slot.DOWN);
                turning();
                break;
            default:
                ui.wide("Vælg et foto", () -> want(Sky.Slot.DAY));
        }
        if (s.kind != Sky.Kind.NORMAL) {
            number("Mørk nat %", Sky.N.DARK, () -> night(true));
        }

        ui.small("Sol, måne og stjerner");
        number("Sol %", Sky.N.SUN, () -> turnTo(false));
        slot("Solens billede", Sky.Slot.SUN);
        number("Måne %", Sky.N.MOON, () -> turnTo(true));
        slot("Månens billede", Sky.Slot.MOON);
        number("Stjerner %", Sky.N.STARS, () -> night(true));
        colour("Stjernernes farve", Sky.Colour.STARS, true);

        ui.small("Skyer");
        number("Synlige %", Sky.N.CLOUDS, () -> { });
        number("Højde", Sky.N.HEIGHT, () -> { });
        number("Fart %", Sky.N.SPEED, () -> { });
        colour("Farve", Sky.Colour.CLOUDS, false);
        slot("Billede", Sky.Slot.CLOUDS);

        ui.small("Luft");
        ui.choice(Lang.t("Klokken"), HOURS[s.get(Sky.N.TIME)], s.get(Sky.N.TIME) != 0,
                () -> put(null, sky().with(Sky.N.TIME, (sky().get(Sky.N.TIME) + 1) % HOURS.length)), () -> put(null, sky().with(Sky.N.TIME, 0)));
        ui.toggle(Lang.t("Skjul regn"), s.get(Sky.N.DRY) == 1, s.get(Sky.N.DRY) == 1, () -> put(null, sky().with(Sky.N.DRY, 1 - sky().get(Sky.N.DRY))),
                () -> put(null, sky().with(Sky.N.DRY, 0)));
        number("Klar luft %", Sky.N.FOG, () -> { });
        colour("Tågens farve", Sky.Colour.FOG, false);
        if (!s.isPlain()) {
            ui.gap(4);
            ui.wide("Nulstil himlen", () -> put(null, Sky.PLAIN));
        }
    }

    private void turning() {
        number("Drejet", Sky.N.TURN, () -> { });
        number("Drejer selv", Sky.N.SPIN, () -> { });
        colour("Farvetone", Sky.Colour.TINT, false);
    }

    private void number(String danish, Sky.N n, Runnable show) {
        int is = sky().get(n);
        ui.number(Lang.t(danish), "sky-" + n.id, is, n.least, n.most, is != n.plain, v -> {
            put("sky-" + n.id, sky().with(n, v));
            show.run();
        }, () -> put(null, sky().with(n, n.plain)));
    }

    private void colour(String danish, Sky.Colour k, boolean dark) {
        int is = sky().get(k), without = without(k);
        Runnable reset = () -> put(null, sky().with(k, -1));
        ui.swatch(Lang.t(danish), 255 << 24 | (is == -1 ? without : is), is != -1, () -> {
            night(dark);
            ui.choose(Lang.t(danish), () -> sky().get(k), v -> ui.theme().sky = sky().with(k, v), reset, false, true, 255 << 24 | without);
        }, reset);
    }

    /** What it is when nobody has chosen. */
    private int without(Sky.Colour k) {
        Sky s = sky();
        switch (k) {
            case TINT: case STARS: case CLOUDS: return -1;
            case NIGHT_TOP: return SkyView.look(s.with(k, -1), AT[2]).top;
            case NIGHT_EDGE: return SkyView.look(s.with(k, -1), AT[2]).edge;
            case TOP: return SkyView.look(s.with(k, -1), AT[0]).top;
            case EDGE: return SkyView.look(s.with(k, -1), AT[0]).edge;
            case UNDER: return SkyView.look(s.with(k, -1), AT[0]).under;
            default: return SkyView.look(s.with(k, -1), AT[0]).fog;
        }
    }

    // ---- pictures

    private void slot(String danish, Sky.Slot at) {
        Film f = sky().film(at);
        ui.slot(Lang.t(danish), f == null ? null : f.at(Pictures.now(), 0), sky().image(at) != null, () -> want(at), () -> put(null, sky().with(at, null)));
    }

    private void want(Sky.Slot at) {
        ui.want(at.most, f -> picture(at, f));
    }

    /** One that is copied, or chosen before it is said where it goes. */
    void pasted(Film f) {
        picture(Sky.Slot.DAY, f);
    }

    void picture(Sky.Slot at, Film f) {
        ui.step(null);
        Sky s = sky();
        boolean whole = at == Sky.Slot.DAY || at == Sky.Slot.NIGHT;
        if (whole && s.kind != Sky.Kind.PHOTO && s.kind != Sky.Kind.AROUND) {
            s = s.with(Sky.Kind.PHOTO);
        }
        // A photo of a sky has its own sun in it. Only the first time: after that it is somebody's choice.
        if ((whole || at.side()) && !anyPhoto(s) && s.get(Sky.N.SUN) == 100 && s.get(Sky.N.MOON) == 100 && s.get(Sky.N.STARS) == 100) {
            s = s.with(Sky.N.SUN, 0).with(Sky.N.MOON, 0).with(Sky.N.STARS, 0);
        }
        s = s.with(at, Pictures.add(f));
        if (at == Sky.Slot.SUN && s.get(Sky.N.SUN) == 0) {
            s = s.with(Sky.N.SUN, 100);
        }
        if (at == Sky.Slot.MOON && s.get(Sky.N.MOON) == 0) {
            s = s.with(Sky.N.MOON, 100);
        }
        if (at == Sky.Slot.CLOUDS && s.get(Sky.N.CLOUDS) == 0) {
            s = s.with(Sky.N.CLOUDS, 100);
        }
        ui.theme().sky = s;
        ui.save();
        if (at == Sky.Slot.SUN || at == Sky.Slot.MOON) {
            turnTo(at == Sky.Slot.MOON);
        } else if (whole) {
            night(at == Sky.Slot.NIGHT);
        } else if (at.side()) {
            turn.go(at.ordinal() < Sky.Slot.UP.ordinal() ? (at.ordinal() - Sky.Slot.NORTH.ordinal()) * 90f : turn.yaw,
                    at == Sky.Slot.UP ? 80f : at == Sky.Slot.DOWN ? -80f : 15f);
        }
    }

    private static boolean anyPhoto(Sky s) {
        for (Sky.Slot at : Sky.Slot.values()) {
            if (at.ordinal() <= Sky.Slot.DOWN.ordinal() && s.image(at) != null) {
                return true;
            }
        }
        return false;
    }
}
