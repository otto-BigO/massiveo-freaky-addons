package com.otto.cellescanner;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * Where everything sits in a theme: what differs from the standard places, and
 * the texts, boxes and pictures somebody has put in. A place that is not in here is the
 * one Part has.
 */
final class Layout {

    /** Something of the user's own. */
    static final class Own {
        final Surface on;
        /** TEXT, BOX, PICTURE or ICON. */
        final Part.Kind kind;
        final Place place;
        /** Which picture, and how it is seen. Only for a PICTURE. */
        final Cover cover;
        /** Which icon. Only for an ICON. */
        final String icon;

        Own(Surface on, Part.Kind kind, Place place) {
            this(on, kind, place, null, null);
        }

        Own(Surface on, Part.Kind kind, Place place, Cover cover, String icon) {
            this.on = on;
            this.cover = cover;
            this.icon = icon;
            this.kind = kind;
            this.place = place.fit(kind);
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Own && on == ((Own) o).on && kind == ((Own) o).kind && place.equals(((Own) o).place)
                    && Objects.equals(cover, ((Own) o).cover) && Objects.equals(icon, ((Own) o).icon);
        }

        /** The same thing in another place. */
        Own at(Place place) {
            return new Own(on, kind, place, cover, icon);
        }

        @Override
        public int hashCode() {
            return place.hashCode();
        }
    }

    /** What the drawing code reads, worked out once. */
    static final class Live {
        final Place[] places = new Place[Part.values().length];
        final int[] sizes = new int[Size.values().length];
        final Own[][] own = new Own[Surface.values().length][];
        final Cover[] covers = new Cover[Part.values().length];
    }

    /** The most own parts on one surface. */
    static final int MOST = 40;
    private static final Place PLAIN = new Place(Place.Side.LEFT, 0, Place.Edge.TOP, 0, 0, 0);

    static volatile Live live = new Layout().live();

    private final Map<Part, Place> places = new EnumMap<Part, Place>(Part.class);
    private final Map<Size, Integer> sizes = new EnumMap<Size, Integer>(Size.class);
    private final List<Own> own = new ArrayList<Own>();
    /** The pictures that fill a background. */
    private final Map<Part, Cover> covers = new EnumMap<Part, Cover>(Part.class);

    Live live() {
        Live l = new Live();
        for (Part p : Part.values()) {
            l.places[p.ordinal()] = get(p);
            l.covers[p.ordinal()] = covers.get(p);
        }
        for (Size s : Size.values()) {
            l.sizes[s.ordinal()] = get(s);
        }
        for (Surface s : Surface.values()) {
            List<Own> here = new ArrayList<Own>();
            for (Own o : own) {
                if (o.on == s) {
                    here.add(o.at(o.place.copy()));
                }
            }
            l.own[s.ordinal()] = here.toArray(new Own[0]);
        }
        return l;
    }

    /** A copy, to be changed and given back with put. */
    Place get(Part p) {
        Place at = places.get(p);
        return at == null ? p.standard() : at.copy();
    }

    void put(Part p, Place at) {
        at = at.copy().fit(p.kind);
        at.shown |= !p.kind.canHide();
        if (at.equals(p.standard())) {
            places.remove(p);
        } else {
            places.put(p, at);
        }
    }

    int get(Size s) {
        Integer v = sizes.get(s);
        return v == null ? s.standard : v;
    }

    void put(Size s, int v) {
        v = Math.max(s.min, Math.min(s.max, v));
        if (v == s.standard) {
            sizes.remove(s);
        } else {
            sizes.put(s, v);
        }
    }

    void reset(Part p) {
        places.remove(p);
    }

    List<Own> own() {
        return new ArrayList<Own>(own);
    }

    /** False when there is no room for more on that surface. */
    boolean add(Own o) {
        int n = 0;
        for (Own other : own) {
            n += other.on == o.on ? 1 : 0;
        }
        return n < MOST && own.add(o);
    }

    void remove(Own o) {
        own.remove(o);
    }

    /** Those on one surface, in the order they are drawn. */
    List<Own> on(Surface s) {
        List<Own> l = new ArrayList<Own>();
        for (Own o : own) {
            if (o.on == s) {
                l.add(o);
            }
        }
        return l;
    }

    /** Changes one that came from {@link #on}: this very one, not another that looks like it. */
    void put(Own was, Place at) {
        for (int i = 0; i < own.size(); i++) {
            if (own.get(i) == was) {
                own.set(i, was.at(at.copy()));
            }
        }
    }

    /** The same place with something else in it. */
    void put(Own was, Own is) {
        for (int i = 0; i < own.size(); i++) {
            if (own.get(i) == was) {
                own.set(i, is);
            }
        }
    }

    Cover cover(Part p) {
        return covers.get(p);
    }

    /** @param c null for none */
    void put(Part p, Cover c) {
        if (c == null || !p.canCover()) {
            covers.remove(p);
        } else {
            covers.put(p, c);
        }
    }

    /** Every picture it needs. */
    Set<String> images() {
        Set<String> all = new TreeSet<String>();
        for (Cover c : covers.values()) {
            all.add(c.image);
        }
        for (Own o : own) {
            if (o.cover != null) {
                all.add(o.cover.image);
            }
        }
        return all;
    }

    /** The icons somebody has put somewhere. */
    Set<String> icons() {
        Set<String> all = new TreeSet<String>();
        for (Own o : own) {
            if (o.icon != null) {
                all.add(o.icon);
            }
        }
        return all;
    }

    /** Those pieces of the other one, in place of what this has of them. */
    void take(Layout l, Set<ThemeFile.Piece> what) {
        for (Part p : Part.values()) {
            // Whether the icons for the features are shown belongs to the icons.
            if (what.contains(p.standard().shown ? ThemeFile.Piece.PLACES : ThemeFile.Piece.ICONS)) {
                put(p, l.get(p));
            }
            if (what.contains(ThemeFile.Piece.PICTURES)) {
                put(p, l.cover(p));
            }
        }
        if (what.contains(ThemeFile.Piece.PLACES)) {
            sizes.clear();
            sizes.putAll(l.sizes);
        }
        own.removeIf(o -> what.contains(piece(o)));
        for (Own o : l.own) {
            if (what.contains(piece(o))) {
                add(o.at(o.place.copy()));
            }
        }
    }

    private static ThemeFile.Piece piece(Own o) {
        return o.kind == Part.Kind.PICTURE ? ThemeFile.Piece.PICTURES : ThemeFile.Piece.PLACES;
    }

    /** Its places on the screen, and not those this has. */
    void screen(Layout l) {
        for (Part p : Part.values()) {
            if (p.surface == Surface.SCREEN) {
                put(p, l.get(p));
            }
        }
    }

    boolean onScreen() {
        for (Part p : places.keySet()) {
            if (p.surface == Surface.SCREEN) {
                return true;
            }
        }
        return false;
    }

    /** How many places and measurements are not the standard ones, and what has been put in besides pictures. */
    int moved() {
        int n = places.size() + sizes.size();
        for (Own o : own) {
            n += o.cover == null ? 1 : 0;
        }
        return n;
    }

    void reset(Size s) {
        sizes.remove(s);
    }

    boolean has(Part p) {
        return places.containsKey(p);
    }

    boolean has(Size s) {
        return sizes.containsKey(s);
    }

    boolean isStandard() {
        return places.isEmpty() && sizes.isEmpty() && own.isEmpty() && covers.isEmpty();
    }

    boolean same(Layout l) {
        return places.equals(l.places) && sizes.equals(l.sizes) && own.equals(l.own) && covers.equals(l.covers);
    }

    Layout copy() {
        Layout l = new Layout();
        for (Map.Entry<Part, Place> e : places.entrySet()) {
            l.places.put(e.getKey(), e.getValue().copy());
        }
        l.sizes.putAll(sizes);
        for (Own o : own) {
            l.own.add(o.at(o.place.copy()));
        }
        l.covers.putAll(covers);
        return l;
    }

    // ---- the file --------------------------------------------------------------

    JsonObject toJson() {
        JsonObject o = new JsonObject(), at = new JsonObject(), how = new JsonObject();
        for (Map.Entry<Part, Place> e : places.entrySet()) {
            at.add(e.getKey().id, e.getValue().toJson(e.getKey().standard()));
        }
        for (Map.Entry<Size, Integer> e : sizes.entrySet()) {
            how.addProperty(e.getKey().id, e.getValue());
        }
        JsonArray mine = new JsonArray();
        for (Own one : own) {
            JsonObject j = one.place.toJson(PLAIN);
            j.addProperty("on", one.on.id);
            j.addProperty("kind", one.kind.name().toLowerCase());
            if (one.cover != null) {
                j.add("cover", one.cover.toJson());
            }
            if (one.icon != null) {
                j.addProperty("icon", one.icon);
            }
            mine.add(j);
        }
        if (!covers.isEmpty()) {
            JsonObject behind = new JsonObject();
            for (Map.Entry<Part, Cover> e : covers.entrySet()) {
                behind.add(e.getKey().id, e.getValue().toJson());
            }
            o.add("pictures", behind);
        }
        o.add("parts", at);
        o.add("sizes", how);
        o.add("own", mine);
        return o;
    }

    /** What can be understood of it. Never null. */
    static Layout fromJson(JsonElement e) {
        Layout l = new Layout();
        if (e == null || !e.isJsonObject()) {
            return l;
        }
        JsonObject o = e.getAsJsonObject();
        for (Map.Entry<String, JsonElement> one : object(o, "parts").entrySet()) {
            Part p = Part.byId(one.getKey());
            if (p != null && one.getValue().isJsonObject()) {
                l.put(p, Place.read(one.getValue().getAsJsonObject(), p.standard()));
            }
        }
        JsonObject how = object(o, "sizes");
        for (Map.Entry<String, JsonElement> one : how.entrySet()) {
            Size s = Size.byId(one.getKey());
            if (s != null) {
                l.put(s, Place.number(how, s.id, s.standard));
            }
        }
        for (Map.Entry<String, JsonElement> one : object(o, "pictures").entrySet()) {
            Part p = Part.byId(one.getKey());
            if (p != null && one.getValue().isJsonObject()) {
                l.put(p, Cover.read(one.getValue().getAsJsonObject()));
            }
        }
        if (o.has("own") && o.get("own").isJsonArray()) {
            for (JsonElement one : o.getAsJsonArray("own")) {
                if (!one.isJsonObject()) {
                    continue;
                }
                JsonObject j = one.getAsJsonObject();
                Part.Kind kind = Place.one(j, "kind", Part.Kind.values(), null);
                String on = Place.string(j, "on"), icon = Place.string(j, "icon");
                Cover cover = Cover.read(object(j, "cover"));
                boolean whole = kind == Part.Kind.TEXT || kind == Part.Kind.BOX || kind == Part.Kind.PICTURE && cover != null
                        || kind == Part.Kind.ICON && Icons.named(icon);
                for (Surface s : Surface.values()) {
                    if (s.id.equals(on) && whole && s != Surface.SKY) {
                        l.add(new Own(s, kind, Place.read(j, PLAIN), kind == Part.Kind.PICTURE ? cover : null,
                                kind == Part.Kind.ICON ? icon : null));
                    }
                }
            }
        }
        return l;
    }

    private static JsonObject object(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e != null && e.isJsonObject() ? e.getAsJsonObject() : new JsonObject();
    }
}
