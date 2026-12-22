package com.otto.cellescanner;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Where everything sits in a theme: what differs from the standard places, and
 * the texts and boxes somebody has put in. A place that is not in here is the
 * one Part has.
 */
final class Layout {

    /** Something of the user's own. */
    static final class Own {
        final Surface on;
        /** TEXT or BOX. */
        final Part.Kind kind;
        final Place place;

        Own(Surface on, Part.Kind kind, Place place) {
            this.on = on;
            this.kind = kind;
            this.place = place.fit(kind);
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Own && on == ((Own) o).on && kind == ((Own) o).kind && place.equals(((Own) o).place);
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
    }

    /** The most own parts on one surface. */
    static final int MOST = 40;
    private static final Place PLAIN = new Place(Place.Side.LEFT, 0, Place.Edge.TOP, 0, 0, 0);

    static volatile Live live = new Layout().live();

    private final Map<Part, Place> places = new EnumMap<Part, Place>(Part.class);
    private final Map<Size, Integer> sizes = new EnumMap<Size, Integer>(Size.class);
    private final List<Own> own = new ArrayList<Own>();

    Live live() {
        Live l = new Live();
        for (Part p : Part.values()) {
            l.places[p.ordinal()] = get(p);
        }
        for (Size s : Size.values()) {
            l.sizes[s.ordinal()] = get(s);
        }
        for (Surface s : Surface.values()) {
            List<Own> here = new ArrayList<Own>();
            for (Own o : own) {
                if (o.on == s) {
                    here.add(new Own(s, o.kind, o.place.copy()));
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
                own.set(i, new Own(was.on, was.kind, at.copy()));
            }
        }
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
        return places.isEmpty() && sizes.isEmpty() && own.isEmpty();
    }

    boolean same(Layout l) {
        return places.equals(l.places) && sizes.equals(l.sizes) && own.equals(l.own);
    }

    Layout copy() {
        Layout l = new Layout();
        for (Map.Entry<Part, Place> e : places.entrySet()) {
            l.places.put(e.getKey(), e.getValue().copy());
        }
        l.sizes.putAll(sizes);
        for (Own o : own) {
            l.own.add(new Own(o.on, o.kind, o.place.copy()));
        }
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
            mine.add(j);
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
        if (o.has("own") && o.get("own").isJsonArray()) {
            for (JsonElement one : o.getAsJsonArray("own")) {
                if (!one.isJsonObject()) {
                    continue;
                }
                JsonObject j = one.getAsJsonObject();
                Part.Kind kind = Place.one(j, "kind", Part.Kind.values(), null);
                String on = Place.string(j, "on");
                for (Surface s : Surface.values()) {
                    if (s.id.equals(on) && (kind == Part.Kind.TEXT || kind == Part.Kind.BOX)) {
                        l.add(new Own(s, kind, Place.read(j, PLAIN)));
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
