package com.otto.cellescanner;

import org.lwjgl.input.Keyboard;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.ImageWriter;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.metadata.IIOMetadataNode;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Random;

import static com.otto.cellescanner.StudioTest.allBack;
import static com.otto.cellescanner.StudioTest.check;
import static com.otto.cellescanner.StudioTest.find;
import static com.otto.cellescanner.StudioTest.frame;
import static com.otto.cellescanner.StudioTest.fresh;
import static com.otto.cellescanner.StudioTest.key;
import static com.otto.cellescanner.StudioTest.need;
import static com.otto.cellescanner.StudioTest.picture;
import static com.otto.cellescanner.StudioTest.press;
import static com.otto.cellescanner.StudioTest.start;
import static com.otto.cellescanner.StudioTest.type;

/** Pictures and icons: into a theme, onto the disk and back, with files that are broken, and drawn by hand. Run by StudioTest. */
final class PictureTest {

    private static File dir, files;

    private PictureTest() {
    }

    static void all() throws Exception {
        dir = Files.createTempDirectory("massiveo").toFile();
        files = new File(dir, "files");
        files.mkdirs();
        ThemeStore.init(dir);
        photos();
        moving();
        broken();
        disk();
        drawing();
        starts();
        backgrounds();
        readable();
        switchOn();
        looks();
    }

    // ---- made up photos ----------------------------------------------------------

    /** An evening over the sea, with a red corner at the top left so it can be seen which way it is turned. */
    static BufferedImage evening(int w, int h, boolean corner) {
        BufferedImage b = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                float t = y / (float) h, sun = Math.max(0f, 1f - (float) Math.hypot(x - w * 0.62, y - h * 0.5) / (h * 0.3f));
                int sky = Style.mix(0xFF27365E, 0xFFE59A62, Math.min(1f, t * 1.9f));
                int sea = Style.mix(0xFF7A5160, 0xFF141C33, (t - 0.55f) * 2.2f);
                int p = t < 0.55f ? Style.mix(sky, 0xFFFFE9B8, sun * sun) : (x / 9 + y / 3) % 7 == 0 ? Style.mix(sea, 0xFFE59A62, 0.3f) : sea;
                b.setRGB(x, y, corner && x < w / 8 && y < h / 8 ? 0xFFFF0000 : p);
            }
        }
        return b;
    }

    static File save(BufferedImage b, String name) throws Exception {
        File f = new File(files, name);
        ImageIO.write(b, name.substring(name.lastIndexOf('.') + 1), f);
        return f;
    }

    private static boolean red(int p) {
        return (p >> 16 & 255) > 190 && (p >> 8 & 255) < 90;
    }

    /** With what a phone writes about how it was held, put in after the first two bytes. */
    private static File held(int how, boolean small) throws Exception {
        // The camera saves it turned; the number says what to do to see it right.
        Img straight = img(evening(320, 200, true));
        int back = how == 6 ? 8 : how == 8 ? 6 : how;
        Img saved = Photo.turned(straight, back);
        BufferedImage b = new BufferedImage(saved.w, saved.h, BufferedImage.TYPE_INT_RGB);
        b.setRGB(0, 0, saved.w, saved.h, saved.argb, 0, saved.w);
        byte[] jpg = Files.readAllBytes(save(b, "plain.jpg").toPath());
        byte[] exif = small ? new byte[] {'E', 'x', 'i', 'f', 0, 0, 'I', 'I', 42, 0, 8, 0, 0, 0, 1, 0, 0x12, 1, 3, 0, 1, 0, 0, 0, (byte) how, 0, 0, 0, 0, 0, 0, 0}
                : new byte[] {'E', 'x', 'i', 'f', 0, 0, 'M', 'M', 0, 42, 0, 0, 0, 8, 0, 1, 1, 0x12, 0, 3, 0, 0, 0, 1, 0, (byte) how, 0, 0, 0, 0, 0, 0};
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        o.write(jpg, 0, 2);
        o.write(new byte[] {(byte) 0xFF, (byte) 0xE1, 0, (byte) (exif.length + 2)});
        o.write(exif);
        o.write(jpg, 2, jpg.length - 2);
        File f = new File(files, "held" + how + ".jpg");
        Files.write(f.toPath(), o.toByteArray());
        return f;
    }

    private static Img img(BufferedImage b) {
        return new Img(b.getWidth(), b.getHeight(), b.getRGB(0, 0, b.getWidth(), b.getHeight(), null, 0, b.getWidth()), true);
    }

    private static void photos() throws Exception {
        Film f = Photo.read(save(evening(4032, 3024, false), "phone.jpg"));
        Img i = f.frames[0];
        check(i.w == 2048 && i.h == 1536 && f.frames.length == 1 && Pictures.named(f.name), "a photo of 12 million pixels becomes 2048 wide");
        for (int how = 1; how <= 8; how++) {
            Img t = Photo.read(held(how, how % 2 == 0)).frames[0];
            need(t.w == 320 && t.h == 200 && red(t.at(8, 8)) && !red(t.at(310, 8)) && !red(t.at(8, 190)), "the right way up: " + how + " " + t.w + "x" + t.h);
        }
        check(true, "held in any of the eight ways, it comes out the right way up");
        Img blur = i.blurred(20);
        check(blur.w <= 240 && Math.abs((blur.at(100, 60) & 255) - (i.at(100f / blur.w * i.w, 60f / blur.h * i.h) & 255)) < 40, "out of focus it is still the same picture");
        check(new Film(new Img[] {i}, 1).name.equals(f.name), "the same picture has the same name");
    }

    // ---- moving ones --------------------------------------------------------------

    private static File gif(int w, int h, int frames, int wait, String after, String name) throws Exception {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("gif").next();
        File f = new File(files, name);
        f.delete();
        writer.setOutput(ImageIO.createImageOutputStream(f));
        writer.prepareWriteSequence(null);
        for (int i = 0; i < frames; i++) {
            // The first is all of it, and the others only a square that has moved.
            BufferedImage b = new BufferedImage(i == 0 ? w : 10, i == 0 ? h : 10, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = b.createGraphics();
            g.setColor(i == 0 ? Color.BLUE : Color.RED);
            g.fillRect(0, 0, w, h);
            g.dispose();
            IIOMetadata m = writer.getDefaultImageMetadata(new ImageTypeSpecifier(b), null);
            IIOMetadataNode root = (IIOMetadataNode) m.getAsTree("javax_imageio_gif_image_1.0");
            IIOMetadataNode at = (IIOMetadataNode) root.getElementsByTagName("ImageDescriptor").item(0);
            at.setAttribute("imageLeftPosition", "" + (i == 0 ? 0 : i * 12 % (w - 10)));
            at.setAttribute("imageTopPosition", "0");
            IIOMetadataNode how = (IIOMetadataNode) root.getElementsByTagName("GraphicControlExtension").item(0);
            if (how == null) {
                how = new IIOMetadataNode("GraphicControlExtension");
                how.setAttribute("userInputFlag", "FALSE");
                how.setAttribute("transparentColorFlag", "FALSE");
                how.setAttribute("transparentColorIndex", "0");
                root.appendChild(how);
            }
            how.setAttribute("disposalMethod", i == 0 ? "doNotDispose" : after);
            how.setAttribute("delayTime", "" + wait);
            m.setFromTree("javax_imageio_gif_image_1.0", root);
            writer.writeToSequence(new IIOImage(b, null, m), null);
        }
        writer.endWriteSequence();
        ((javax.imageio.stream.ImageOutputStream) writer.getOutput()).close();
        return f;
    }

    private static void moving() throws Exception {
        Film f = Photo.read(gif(120, 40, 5, 8, "doNotDispose", "a.gif"));
        check(f.frames.length == 5 && f.ms == 80 && f.frames[0].w == 120, "five frames, 80 ms each");
        check(red(f.frames[3].at(14, 5)) && red(f.frames[3].at(38, 5)) && !red(f.frames[3].at(80, 5)) && f.frames[3].at(80, 5) == 0xFF0000FF,
                "each lies on top of those before it");
        f = Photo.read(gif(120, 40, 5, 0, "restoreToPrevious", "b.gif"));
        check(!red(f.frames[3].at(14, 5)) && red(f.frames[3].at(38, 5)) && f.ms == 100, "or in place of them, when that is what it says");
        f = Photo.read(gif(700, 500, 300, 4, "doNotDispose", "c.gif"));
        long all = 0;
        for (Img i : f.frames) {
            all += i.argb.length;
        }
        check(f.frames.length <= Pictures.FRAMES && f.frames.length >= 90 && all <= 4100000 && f.ms == 40 * 300 / f.frames.length,
                "300 large frames become " + f.frames.length + " small ones that take as long");
        File png = new File(files, f.name + ".png");
        Pictures.write(f.frames, png);
        Film again = Pictures.read(png, f.name);
        check(again.frames.length == f.frames.length && again.ms == f.ms && Arrays.equals(again.frames[7].argb, f.frames[7].argb), "and are the same from the disk");
        need(f.at(0, 0) == f.frames[0] && f.at(f.ms, 0) == f.frames[1] && f.at((long) f.ms * f.frames.length, 0) == f.frames[0], "round and round");
    }

    // ---- files that are not what they say -------------------------------------------

    private static boolean refused(File f, boolean photo) {
        try {
            if (photo) {
                Photo.read(f);
            } else {
                Pictures.read(f, "0123456789abcdef");
            }
            return false;
        } catch (IOException e) {
            return true;
        }
    }

    private static void broken() throws Exception {
        File good = save(evening(300, 200, false), "good.png"), bad = new File(files, "bad.png");
        byte[] b = Files.readAllBytes(good.toPath());
        byte[] huge = b.clone();
        huge[16] = 0;
        huge[17] = 1; // says it is 65 thousand times 65 thousand
        huge[20] = 0;
        huge[21] = 1;
        java.util.zip.CRC32 sum = new java.util.zip.CRC32();
        sum.update(huge, 12, 17);
        for (int i = 0; i < 4; i++) {
            huge[29 + i] = (byte) (sum.getValue() >>> 24 - 8 * i);
        }
        Files.write(bad.toPath(), huge);
        long before = System.nanoTime();
        check(refused(bad, false) && refused(bad, true) && System.nanoTime() - before < 20000000000L, "one that says it is enormous is not unpacked");
        try (RandomAccessFile r = new RandomAccessFile(new File(files, "long.png"), "rw")) {
            r.setLength(130L << 20);
        }
        check(refused(new File(files, "long.png"), true) && refused(new File(files, "none.png"), true), "nor one that is too long, or not there");
        new File(files, "long.png").delete();
        Random rng = new Random(7);
        int read = 0, photos = 0;
        File gif = gif(60, 20, 4, 5, "doNotDispose", "d.gif");
        byte[][] from = {b, Files.readAllBytes(gif.toPath()), Files.readAllBytes(held(6, true).toPath())};
        for (int i = 0; i < 1500; i++) {
            byte[] c = from[i % 3].clone();
            for (int n = rng.nextInt(12); n >= 0; n--) {
                c[rng.nextInt(i % 2 == 0 ? Math.min(200, c.length) : c.length)] = (byte) rng.nextInt();
            }
            Files.write(bad.toPath(), rng.nextInt(4) == 0 ? Arrays.copyOf(c, rng.nextInt(c.length)) : c);
            read += refused(bad, false) ? 0 : 1;
            try {
                Photo.open(bad, Photo.turn(bad), 2048);
                photos++;
            } catch (IOException | RuntimeException no) {
                // which is what read makes a message of
            }
        }
        check(true, "1500 damaged files: " + (read + photos) + " could still be read, and none of them did any harm");
        for (String name : new String[] {"../../secret", "0123456789abcdef/x", "", "0123456789ABCDEF", "0123456789abcdef-1000-20"}) {
            need(!Pictures.named(name), "not a name: " + name);
        }
        need(Icons.named("auto-mine") && !Icons.named("../x") && !Icons.named(""), "names of icons");
    }

    // ---- to the disk and back ------------------------------------------------------

    private static void settle() throws Exception {
        for (int i = 0; i < 3; i++) {
            Pictures.settle();
        }
    }

    private static void disk() throws Exception {
        Film f = Photo.read(new File(files, "phone.jpg"));
        Theme t = new Theme("Billeder");
        t.layout.put(Part.WINDOW_CARD, new Cover(Pictures.add(f)).with(Cover.ZOOM, 150).with(Cover.DIM, 40).with(Cover.BLUR, 3));
        t.layout.add(new Layout.Own(Surface.CARD, Part.Kind.PICTURE, new Place(Place.Side.LEFT, 3, Place.Edge.TOP, 4, 20, 20), new Cover(f.name), null));
        t.layout.add(new Layout.Own(Surface.CARD, Part.Kind.ICON, new Place(Place.Side.LEFT, 3, Place.Edge.TOP, 4, 12, 12), null, "egen-1"));
        Icon i = IconEditor.from("auto-mine", t).more(0).more(1).speed(90);
        t.icon("auto-mine", i.with(Icon.State.HOVER, 2, new int[144]));
        t.icon("egen-1", Icon.of(16, new int[256]).sized(32));
        ThemeStore.make("Billeder", t);
        settle();
        String id = ThemeStore.current();
        File folder = ThemeStore.folder(), png = new File(folder, "images/" + f.name + ".png");
        check(png.isFile() && new File(folder, "icons/auto-mine.png").isFile() && new File(folder, "icons/egen-1.png").isFile(), "pictures and icons are in the folder of the theme");
        String raw = new String(Files.readAllBytes(png.toPath()), "ISO-8859-1");
        check(!raw.contains("Exif") && !raw.contains("tEXt") && !raw.contains("iTXt"), "and with nothing in them but the picture");
        Theme was = ThemeStore.now().copy("");
        ThemeStore.init(dir);
        check(ThemeStore.now().sameLook(was), "the same after a restart");
        Pictures.get(f.name);
        settle();
        check(Pictures.get(f.name) != null && Pictures.get(f.name).frames[0].w == 2048, "and the picture is read when it is asked for");

        ThemeStore.make("Kopi", ThemeStore.now());
        settle();
        File copy = ThemeStore.folder();
        check(!copy.equals(folder) && new File(copy, "images/" + f.name + ".png").length() == png.length() && new File(copy, "icons/egen-1.png").isFile(), "a copy has its own");
        ThemeStore.remove(id);
        check(!folder.exists() && ThemeStore.now().sameLook(was), "and does not mind that the first one is deleted");

        Theme less = ThemeStore.now().copy("");
        less.icon("egen-1", null);
        less.layout.put(Part.WINDOW_CARD, (Cover) null);
        for (Layout.Own o : less.layout.own()) {
            less.layout.remove(o);
        }
        ThemeStore.put(less, true);
        settle();
        check(!new File(copy, "icons/egen-1.png").exists() && new File(copy, "images/" + f.name + ".png").exists(), "an icon that is gone is gone; a picture stays while it can be undone");
        ThemeStore.init(dir);
        check(!new File(copy, "images/" + f.name + ".png").exists(), "and is thrown out the next time the game starts");

        // Somebody else's files.
        File icon = new File(copy, "icons/auto-mine.png");
        byte[] good = Files.readAllBytes(icon.toPath());
        Files.write(icon.toPath(), Arrays.copyOf(good, 60));
        ThemeStore.reload();
        check(ThemeStore.now().icons.isEmpty() && ThemeStore.ids().size() == 2, "a broken icon is left out, and the theme is still there");
        Files.write(icon.toPath(), good);
        ThemeStore.reload();
        check(ThemeStore.now().icons.get("auto-mine").frames == 3 && ThemeStore.now().icons.get("auto-mine").ms == 90, "and is back when it is whole again");
        String json = "{format:1,name:'x',values:{},layout:{pictures:{'window.back':{image:'../../../x'},'window.edge':{image:'0123456789abcdef'},"
                + "'card.back':{image:'0123456789abcdef',zoom:99999,dim:-5,blur:'a',see:0}},own:[{on:'card',kind:'picture'},{on:'card',kind:'icon',icon:'../x'},"
                + "{on:'card',kind:'control'}]},icons:{'../x':{size:16,states:['normal']},'a':{size:9999},'b':[]}}";
        Theme odd = Theme.fromJson(new com.google.gson.JsonParser().parse(json).getAsJsonObject(), copy);
        Cover c = odd.layout.cover(Part.CARD_CARD);
        check(odd.layout.cover(Part.WINDOW_CARD) == null && odd.layout.cover(Part.WINDOW_EDGE) == null && odd.layout.own().isEmpty() && odd.icons.isEmpty()
                && c.get(Cover.ZOOM) == 800 && c.get(Cover.DIM) == 0 && c.get(Cover.BLUR) == 0 && c.get(Cover.SEE) == 5, "a theme cannot point out of its folder, and numbers are kept within bounds");
        Cover gone = new Cover("fedcba9876543210");
        gone.draw(StudioTest.look, new Box(0, 0, 50, 50), true, 1f);
        settle();
        check(Pictures.get("fedcba9876543210") == null, "a picture that is not there is not drawn");
    }

    // ---- drawn by hand -------------------------------------------------------------

    private static void stroke(int x0, int y0, int x1, int y1) throws Exception {
        int[] a = StudioTest.ui.editor.middle(x0, y0), b = StudioTest.ui.editor.middle(x1, y1);
        StudioTest.drag(a[0], a[1], b[0] - a[0], b[1] - a[1], false);
    }

    private static int px(int x, int y) {
        IconEditor e = StudioTest.ui.editor;
        return e.icon().get(e.state, e.frame)[y * e.icon().size + x];
    }

    private static int count() {
        int n = 0;
        IconEditor e = StudioTest.ui.editor;
        for (int p : e.icon().get(e.state, e.frame)) {
            n += p != 0 ? 1 : 0;
        }
        return n;
    }

    private static void drawing() throws Exception {
        fresh();
        StudioUi ui = StudioTest.ui;
        press("Tegn ikoner");
        picture("30-alle-ikoner", 0, 0);
        ui.edit("esp");
        IconEditor e = ui.editor;
        frame(0, 0);
        check(ui.theme().isStandard() && ThemeStore.current().equals(ThemeStore.STANDARD) && e.icon().size == 12 && e.icon().has(Icon.State.ON), "opening an icon changes nothing");
        Theme before = start();
        press("Tøm");
        check(count() == 0 && ThemeStore.now().icons.containsKey("esp"), "emptied, in a theme of its own");
        scrollTo("12 x 12");
        press("12 x 12");
        check(e.icon().size == 16, "a size larger");
        e.put(Icon.of(16, new int[256]));
        frame(0, 0);

        e.colour = 0xFF33AA55;
        press("Streg");
        stroke(1, 1, 14, 1);
        check(count() == 14 && px(1, 1) == 0xFF33AA55 && px(14, 1) == 0xFF33AA55, "a line");
        press("Firkant");
        stroke(1, 3, 6, 8);
        check(count() == 14 + 20 && px(3, 5) == 0, "a rectangle");
        press("Fyldt");
        stroke(8, 3, 13, 8);
        check(count() == 34 + 36, "a filled one");
        press("Fyld ud");
        stroke(3, 5, 3, 5);
        check(count() == 70 + 16 && px(1, 3) == 0xFF33AA55, "filled in, and no further than its edge");
        press("Viskelæder");
        stroke(8, 3, 13, 3);
        check(count() == 80, "rubbed out");
        press("Fortryd");
        check(count() == 86, "one stroke is one undo");
        press("Gentag");
        press("Tøm");
        press("Cirkel");
        stroke(2, 2, 13, 13);
        check(px(2, 2) == 0 && px(7, 2) != 0 && px(7, 7) != 0 && px(13, 8) != 0, "a filled circle");
        press("Tøm");
        press("Blyant");
        press("Spejl");
        stroke(1, 4, 5, 9);
        check(px(1, 4) != 0 && px(14, 4) != 0 && px(5, 9) != 0 && px(10, 9) != 0 && count() == 12, "both sides at once");
        press("Spejl");
        press("Flyt");
        stroke(5, 5, 7, 4);
        check(px(3, 3) != 0 && px(1, 4) == 0, "moved");
        int[] was = e.icon().get(e.state, 0).clone();
        for (int i = 0; i < 4; i++) {
            press("Drej");
        }
        press("Vend om");
        need(!Arrays.equals(was, e.icon().get(e.state, 0)), "flipped");
        press("Vend om");
        press("Vend på hovedet");
        press("Vend på hovedet");
        check(Arrays.equals(was, e.icon().get(e.state, 0)), "four turns and two flips are none");
        press("Blyant");
        e.colour = 0xFFCC4422;
        stroke(0, 15, 3, 15);
        press("Tag farve");
        stroke(3, 3, 3, 3);
        check(e.colour == 0xFF33AA55 && e.tool == IconEditor.Tool.PENCIL, "a colour taken from the icon, and the pencil again");
        stroke(-1, 5, 20, 5);
        check(px(0, 5) != 0 && px(15, 5) != 0, "in from the outside and out again");

        // States and frames.
        press("Mus over (auto)");
        need(e.icon().get(e.state, 0)[5 * 16] != e.icon().get(Icon.State.NORMAL, 0)[5 * 16], "it is a little lighter");
        stroke(0, 0, 0, 0);
        check(e.icon().has(Icon.State.HOVER) && !e.icon().has(Icon.State.OFF) && e.icon().get(Icon.State.NORMAL, 0)[0] == 0, "a state is there once something is drawn in it");
        picture("31-ikon-tegner", 250, 150);
        press("Lav den automatisk");
        check(!e.icon().has(Icon.State.HOVER), "and can be made by itself again");
        press("Normal");
        for (int i = 0; i < 20; i++) {
            if (e.icon().frames < 16) {
                StudioTest.w = 640;
                scrollTo("Et billede mere");
                press("Et billede mere");
            }
        }
        check(e.icon().frames == 16 && e.frame == 15, "16 frames, and no more");
        ui.key((char) 0, Keyboard.KEY_COMMA, false, false, null);
        key(Keyboard.KEY_COMMA, false, false);
        need(e.frame == 13, "frame " + e.frame);
        stroke(9, 12, 12, 12);
        check(e.icon().get(Icon.State.NORMAL, 13)[12 * 16 + 9] != 0 && e.icon().get(Icon.State.NORMAL, 12)[12 * 16 + 9] == 0, "each is drawn by itself");
        need(e.icon().img(Icon.State.NORMAL, 13L * e.icon().ms) != e.icon().img(Icon.State.NORMAL, 12L * e.icon().ms), "and it moves");

        // The colour that goes with the theme.
        scrollTo("Følger temaets farve");
        int[] on = find("Følger temaets farve");
        ui.click(StudioTest.w - 7 - 10 - 9, on[1] + 2, false);
        frame(0, 0);
        check(e.icon().accent == (e.colour & 0xFFFFFF), "a colour that follows the theme");
        ui.theme().set(ThemeKey.ACCENT, 0xFF0000);
        ui.theme().use();
        check(e.icon().img(Icon.State.NORMAL, 0).at(0, 5) == 0xFFFF0000, "is the theme's");
        ui.theme().reset(ThemeKey.ACCENT);
        allBack(before, "everything drawn");
        check(ui.editor != null && ui.editor.icon().size == 12, "and ours is there again");
        key(Keyboard.KEY_ESCAPE, false, false);
        check(ui.editor == null, "Esc goes back to the canvas");

        Random rng = new Random(12);
        ui.edit("tandhjul");
        for (int i = 0; i < 600; i++) {
            frame(0, 0);
            ui.editor.tool = IconEditor.Tool.values()[rng.nextInt(8)];
            ui.editor.mirror = rng.nextBoolean();
            stroke(rng.nextInt(14) - 1, rng.nextInt(12), rng.nextInt(30) - 8, rng.nextInt(30) - 8);
        }
        check(true, "600 strokes all over the place");
        ui.edit(null);
    }

    /** Down the panel on the right until this is in sight. */
    private static void scrollTo(String word) throws Exception {
        for (int way : new int[] {-1, 1}) {
            for (int i = 0; i < 60; i++) {
                for (int n = 0; n < StudioTest.look.words.size(); n++) {
                    int y = StudioTest.look.at.get(n)[1];
                    if (StudioTest.look.words.get(n).equals(word) && y > 24 && y < StudioTest.h - 16) {
                        return;
                    }
                }
                StudioTest.ui.wheel(StudioTest.w - 40, 200, way);
                frame(0, 0);
            }
        }
        throw new AssertionError("cannot be scrolled to: " + word);
    }

    /** Waits for the photo that is being read. */
    private static void fetched() throws Exception {
        for (int i = 0; i < 600 && StudioTest.ui.fetching(); i++) {
            Thread.sleep(20);
            frame(0, 0);
        }
        frame(0, 0);
    }

    private static void starts() throws Exception {
        fresh();
        StudioUi ui = StudioTest.ui;
        ui.go(Surface.BUBBLE);
        frame(0, 0);
        Theme before = start();
        press("+ Ikon");
        check(ui.editor != null && ui.editor.starting && ui.theme().layout.on(Surface.BUBBLE).size() == 1, "a new icon asks what to start from");
        picture("32-start-fra", 0, 0);
        StudioTest.chosen = save(evening(500, 300, false), "small.png");
        press("Et foto");
        fetched();
        check(ui.editor.icon().size == 32 && !ui.editor.starting, "from a photo, as pixels");
        picture("33-ikon-fra-foto", 0, 0);
        ui.editor.starting = true;
        frame(0, 0);
        scrollTo("Ting fra Minecraft");
        int[] at = find("Ting fra Minecraft");
        ui.click(at[0] + 20, at[1] + 18, false);
        frame(0, 0);
        type("diam");
        frame(0, 0);
        need(ui.editor.search.equals("diam"), "wrote " + ui.editor.search);
        scrollTo("Ting fra Minecraft");
        at = find("Ting fra Minecraft");
        ui.click(at[0] + 8, at[1] + 40, false);
        frame(0, 0);
        check(ui.editor.icon().size == 16 && ui.editor.icon().get(Icon.State.NORMAL, 0)[60] == 0xFF33CCDD, "from a thing in Minecraft");
        StudioTest.onClipboard = evening(90, 90, false);
        ui.key('v', Keyboard.KEY_V, true, false, "");
        fetched();
        check(ui.editor.icon().size == 32, "and from what has been copied, with Ctrl+V");
        press("Fortryd");
        allBack(before, "the new icon");
        check(ui.editor == null, "with the icon gone there is nothing to draw on");
        for (String id : Icons.OURS.keySet()) {
            Icon i = IconEditor.from(id, ui.theme());
            int n = 0;
            for (int p : i.get(Icon.State.NORMAL, 0)) {
                n += p != 0 ? 1 : 0;
            }
            need(n > 12 && n < 140 && !IconEditor.title(id).equals(id), "an icon with something in it and a name: " + id);
            for (int size : Icon.SIZES) {
                need(i.sized(size).size == size, "size");
            }
        }
        for (Hub.Entry e : HubList.all()) {
            need(Icons.OURS.containsKey(Icons.slug(e.name)) && Icons.of(e.name).equals(Icons.slug(e.name)) && Icons.of(Lang.t(e.name)).equals(Icons.slug(e.name)), "no icon for " + e.name);
        }
        check(Icons.OURS.size() == 38, "38 icons of our own, one for each feature");
    }

    private static void backgrounds() throws Exception {
        fresh();
        StudioUi ui = StudioTest.ui;
        ui.go(Surface.WINDOW);
        frame(0, 0);
        Theme before = start();
        StudioTest.chosen = new File(files, "phone.jpg");
        press("Billede i baggrunden");
        check(ThemeStore.current().equals(ThemeStore.STANDARD), "nothing before it has been read");
        fetched();
        Cover c = ui.theme().layout.cover(Part.WINDOW_CARD);
        check(c != null && ThemeStore.now().layout.cover(Part.WINDOW_CARD).equals(c), "a photo from the phone behind the menu");
        picture("34-foto-i-menuen", 0, 0);
        ui.pick(new StudioUi.Pick(Part.WINDOW_CARD));
        frame(0, 0);
        scrollTo("Zoom %");
        int[] at = find("Zoom %");
        for (int i = 0; i < 3; i++) {
            ui.click(StudioTest.w - 7 - 10 - 6, at[1] + 2, false);
            frame(0, 0);
        }
        check(ui.theme().layout.cover(Part.WINDOW_CARD).get(Cover.ZOOM) == 103, "made larger, one at a time: " + ui.theme().layout.cover(Part.WINDOW_CARD).get(Cover.ZOOM));
        Cover now = ui.theme().layout.cover(Part.WINDOW_CARD);
        ui.theme().layout.put(Part.WINDOW_CARD, now.with(Cover.ZOOM, 200));
        ui.save();
        frame(0, 0);
        // The bottom left of the page: nothing but the background there.
        int[] spot = empty();
        StudioTest.drag(spot[0], spot[1], 40, -20, false);
        Cover moved = ui.theme().layout.cover(Part.WINDOW_CARD);
        check(moved.get(Cover.X) < 50 && moved.get(Cover.Y) > 50, "and pulled about with the mouse: " + moved.get(Cover.X) + ", " + moved.get(Cover.Y));
        StudioTest.onClipboard = evening(200, 100, true);
        ui.key('v', Keyboard.KEY_V, true, false, "");
        fetched();
        check(!ui.theme().layout.cover(Part.WINDOW_CARD).image.equals(moved.image) && ui.theme().layout.cover(Part.WINDOW_CARD).get(Cover.DIM) == moved.get(Cover.DIM), "another one with Ctrl+V, as dark as the first");
        ui.pick(null);
        ui.key('v', Keyboard.KEY_V, true, false, "");
        fetched();
        check(ui.theme().layout.on(Surface.WINDOW).size() == 1 && ui.theme().layout.on(Surface.WINDOW).get(0).kind == Part.Kind.PICTURE, "with nothing chosen it is put in by itself");
        StudioTest.onClipboard = null;
        ui.key('v', Keyboard.KEY_V, true, false, "");
        fetched();
        check("Du har ikke kopieret et billede.".equals(ui.note()), "and with nothing copied it says so");
        StudioTest.chosen = new File(files, "bad.png");
        Files.write(StudioTest.chosen.toPath(), new byte[] {1, 2, 3});
        Theme same = start();
        press("+ Billede");
        fetched();
        check("Kan ikke læse billedet.".equals(ui.note()) && ui.theme().sameLook(same), "a file that is no picture changes nothing");
        StudioTest.chosen = null;
        press("+ Billede");
        fetched();
        need(ui.theme().sameLook(same), "nor does closing the window");
        ui.pick(null);
        frame(0, 0);
        Files.copy(new File(files, "small.png").toPath(), new File(ThemeStore.folder(), "min sol.png").toPath());
        ui.pick(new StudioUi.Pick(Part.WINDOW_CARD));
        frame(0, 0);
        frame(0, 0);
        frame(0, 0);
        scrollTo("min sol.png");
        String image = ui.theme().layout.cover(Part.WINDOW_CARD).image;
        press("min sol.png");
        fetched();
        check(!ui.theme().layout.cover(Part.WINDOW_CARD).image.equals(image), "or one that lies in the folder of the theme");
        scrollTo("Åbn mappe");
        press("Åbn mappe");
        check(ThemeStore.folder().equals(StudioTest.opened), "which can be opened from there");
        allBack(before, "the pictures");
    }

    /** Somewhere in the menu where there is only what is behind it. */
    private static int[] empty() {
        StudioUi ui = StudioTest.ui;
        for (int y = StudioTest.h - 30; y > 60; y -= 2) {
            for (int x = 130; x < 470; x += 2) {
                if (new StudioUi.Pick(Part.WINDOW_CARD).equals(ui.at(x, y))) {
                    return new int[] {x, y};
                }
            }
        }
        // The page and the list cover it: they are locked, as somebody would do it.
        for (Part p : new Part[] {Part.PAGE, Part.LIST, Part.HEAD}) {
            ui.lock(new StudioUi.Pick(p));
        }
        return new int[] {300, 200};
    }

    // ---- a theme out of a photo --------------------------------------------------------

    private static BufferedImage plain(int rgb, int other) {
        BufferedImage b = new BufferedImage(200, 120, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < 120; y++) {
            for (int x = 0; x < 200; x++) {
                b.setRGB(x, y, (x / 40 + y / 40) % 3 == 0 ? other : rgb);
            }
        }
        return b;
    }

    private static void readable() throws Exception {
        BufferedImage[] all = {evening(400, 260, false), plain(0xFFFFFF, 0xF0F0FF), plain(0, 0x101010), plain(0xFFEE00, 0xFF0000), plain(0x00FF66, 0x003311), plain(0x808080, 0x909090), plain(0x2255FF, 0xFFFFFF)};
        for (int i = 0; i < all.length; i++) {
            Theme t = new Theme("");
            Film f = new Film(new Img[] {img(all[i])}, 1000);
            Palette.into(t, f);
            int window = t.get(ThemeKey.WINDOW), light = Math.round(255 * (100 - t.layout.cover(Part.WINDOW_CARD).get(Cover.DIM)) / 100f);
            for (ThemeKey k : new ThemeKey[] {ThemeKey.TEXT, ThemeKey.TEXT_DIM, ThemeKey.TEXT_LIST, ThemeKey.ACCENT}) {
                need(Palette.contrast(t.get(k), window) >= 4.5, "photo " + i + ": " + k + " on the window");
            }
            need(Palette.contrast(t.get(ThemeKey.TEXT), t.get(ThemeKey.BUTTON_HOVER)) >= 4.5, "photo " + i + ": on a button");
            for (int p : f.frames[0].sized(16, 16).argb) {
                double c = Palette.contrast(t.get(ThemeKey.TEXT_DIM), Img.times(p, 255 << 24 | light << 16 | light << 8 | light));
                need(c >= 4.5, "photo " + i + ": on the picture itself, " + c);
            }
            float[] accent = Palette.hsv(t.get(ThemeKey.ACCENT));
            need(accent[1] < 0.55f, "photo " + i + ": the colour is calm, " + accent[1]);
        }
        check(true, "a theme from any of seven photos can be read, and is calm");
        fresh();
        StudioTest.ui.go(Surface.WINDOW);
        frame(0, 0);
        StudioTest.chosen = save(all[0], "sun.png");
        press("Tema ud fra et foto");
        fetched();
        picture("35-tema-fra-foto", 0, 0);
        check(StudioTest.ui.theme().has(ThemeKey.ACCENT) && StudioTest.ui.undo() && StudioTest.ui.theme().isStandard(), "and is one step to undo");
        StudioTest.ui.redo();
    }

    // ---- shown in the menu --------------------------------------------------------------

    private static void switchOn() throws Exception {
        StudioUi ui = StudioTest.ui;
        ui.go(Surface.WINDOW);
        frame(0, 0);
        scrollTo("Vis ikoner");
        int[] at = find("Vis ikoner");
        Theme before = start();
        ui.click(StudioTest.w - 7 - 10 - 9, at[1] + 2, false);
        frame(0, 0);
        check(Part.LIST_ICON.place() != null && ui.theme().layout.get(Part.LIST_ICON).shown && ui.theme().layout.get(Size.WINDOW_W) == 416, "one switch shows the icons, and makes room for them");
        picture("36-ikoner-i-menuen", 0, 0);
        ui.go(Surface.BUBBLE);
        picture("37-ikon-i-boble", 0, 0);
        ui.go(Surface.BOT);
        picture("38-ikoner-i-bot-hud", 0, 0);
        ui.go(Surface.CARD);
        picture("39-ikoner-i-kortet", 0, 0);
        ui.go(Surface.WINDOW);
        frame(0, 0);
        scrollTo("Vis ikoner");
        at = find("Vis ikoner");
        ui.click(StudioTest.w - 7 - 10 - 9, at[1] + 2, false);
        frame(0, 0);
        check(ui.theme().sameLook(before), "and takes all of it back");
        ui.undo();
        frame(0, 0);

        // Twice on an icon in the list.
        Box b = ui.outOf(new StudioUi.Pick(Part.LIST_ICON));
        int x = b.x + b.w / 2, y = b.y + b.h / 2;
        ui.click(x, y, false);
        ui.release(x, y);
        frame(x, y);
        ui.click(x, y, true);
        frame(0, 0);
        check(ui.editor != null && ui.editor.id.equals("auto-mine") && !ui.busy(), "double-click on an icon draws it");
        ui.edit(null);
    }

    /** What it looks like for whoever plays: the menu by itself, with a photo and icons, in both languages. */
    private static void looks() throws Exception {
        for (String lang : new String[] {"da", "en"}) {
            MassiveOsFreakyAddons.config.language = lang;
            StudioTest.ui.theme().use();
            HubUi hub = new HubUi(() -> { });
            hub.open("Auto Mine", "Mine");
            HubPreview.Picture p = new HubPreview.Picture(560, 260);
            for (int i = 0; i < 8; i++) {
                p.world();
                hub.draw(p, 560, 260, 100, 88, 100000 + i * 100);
            }
            p.save(new File(StudioTest.out, "40-menu-" + lang + ".png"), 2);
        }
        MassiveOsFreakyAddons.config.language = "da";
        for (int[] size : new int[][] {{400, 230}, {430, 240}, {1000, 540}}) {
            StudioTest.w = size[0];
            StudioTest.h = size[1];
            StudioTest.ui.edit("kister");
            picture("41-tegner-" + size[0], 0, 0);
            StudioTest.ui.editor.starting = true;
            picture("42-start-" + size[0], 0, 0);
            StudioTest.ui.edit(null);
        }
        StudioTest.w = 640;
        StudioTest.h = 360;
    }
}
