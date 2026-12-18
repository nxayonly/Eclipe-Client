package com.eclipe.arcanum.menu;

import com.eclipe.arcanum.menu.Modules.Feature;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import net.fabricmc.loader.api.FabricLoader;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;

public final class ClientSettings {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path DIRECTORY = FabricLoader.getInstance().getConfigDir().resolve("eclipe-client");
    private static final Path ACTIVE = DIRECTORY.resolve("active.json");
    private static final Path PROFILES = DIRECTORY.resolve("profiles");
    private static final Pattern PROFILE_NAME = Pattern.compile("[a-zA-Z0-9_-]{1,40}");
    private static final Pattern COLOR = Pattern.compile("#[0-9a-fA-F]{6}");
    private static final int FILE_LIMIT = 256 * 1024;
    private static final Map<Feature, List<Control>> CONTROLS = controls();
    private static final Map<Feature, Map<String, Control>> BY_ID = byId();
    private static Data active = load();

    enum Kind { TOGGLE, RANGE, NUMBER, CHOICE, COLOR, TEXT }

    record Control(String id, String label, Kind kind, JsonPrimitive initial, float min, float max, List<String> choices) {
        static Control toggle(String id, String label, boolean value) {
            return new Control(id, label, Kind.TOGGLE, new JsonPrimitive(value), 0, 1, List.of());
        }

        static Control range(String id, String label, float value, float min, float max) {
            return new Control(id, label, Kind.RANGE, new JsonPrimitive(value), min, max, List.of());
        }

        static Control number(String id, String label, int value, int min, int max) {
            return new Control(id, label, Kind.NUMBER, new JsonPrimitive(value), min, max, List.of());
        }

        static Control text(String id, String label, String value) {
            return new Control(id, label, Kind.TEXT, new JsonPrimitive(value), 0, 0, List.of());
        }

        static Control color(String id, String label, String value) {
            return new Control(id, label, Kind.COLOR, new JsonPrimitive(value), 0, 0, List.of());
        }

        static Control choice(String id, String label, String... choices) {
            return new Control(id, label, Kind.CHOICE, new JsonPrimitive(choices[0]), 0, 0, List.of(choices));
        }

        JsonPrimitive validate(JsonElement value) {
            if (!(value instanceof JsonPrimitive entry)) return initial;
            try {
                return switch (kind) {
                    case TOGGLE -> entry.isBoolean() ? entry : initial;
                    case RANGE -> new JsonPrimitive(bound(entry.getAsFloat(), initial.getAsFloat(), min, max));
                    case NUMBER -> new JsonPrimitive(Math.round(bound(entry.getAsFloat(), initial.getAsFloat(), min, max)));
                    case CHOICE -> choices.contains(entry.getAsString()) ? entry : initial;
                    case COLOR -> COLOR.matcher(entry.getAsString()).matches() ? entry : initial;
                    case TEXT -> {
                        String text = entry.getAsString();
                        yield new JsonPrimitive(text.substring(0, Math.min(text.length(), 200)));
                    }
                };
            } catch (RuntimeException e) {
                return initial;
            }
        }
    }

    static final class Data {
        Map<String, ModuleState> modules = new HashMap<>();
        Global global = new Global();
        List<Waypoint> waypoints = new ArrayList<>();
        List<String> friends = new ArrayList<>();
    }

    static final class Global {
        int hubKey = GLFW.GLFW_KEY_RIGHT_SHIFT;
        float opacity = .94f;
        float animation = 1f;
        boolean blur = true;
        boolean notifications = true;
        boolean snap = true;
        boolean chroma;
        String accent = "#A855F7";
        String font = "Minecraft";
    }

    static final class ModuleState {
        boolean enabled;
        boolean favorite;
        int key = -1;
        float x = .02f;
        float y = .03f;
        float scale = 1f;
        Map<String, JsonPrimitive> values = new HashMap<>();
        List<KeyTile> keys;
    }

    static final class KeyTile {
        int code;
        String label;
        int x;
        int y;
        int width;
        int height;

        KeyTile(int code, String label, int x, int y, int width, int height) {
            this.code = code;
            this.label = label;
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
        }
    }

    record Waypoint(String name, String world, String dimension, double x, double y, double z) { }

    static Data data() { return active; }
    static Global global() { return active.global; }
    static ModuleState module(Feature feature) { return active.modules.get(feature.id()); }
    static List<Control> settings(Feature feature) { return CONTROLS.get(feature); }

    static JsonPrimitive value(Feature feature, Control control) {
        return module(feature).values.getOrDefault(control.id, control.initial);
    }

    static void set(Feature feature, Control control, JsonPrimitive entry) {
        module(feature).values.put(control.id, control.validate(entry));
    }

    private static JsonPrimitive value(Feature feature, String id) {
        return value(feature, java.util.Objects.requireNonNull(BY_ID.get(feature).get(id), id));
    }

    private static Map<Feature, Map<String, Control>> byId() {
        Map<Feature, Map<String, Control>> result = new EnumMap<>(Feature.class);
        CONTROLS.forEach((feature, list) -> {
            Map<String, Control> index = new HashMap<>();
            for (Control control : list) index.put(control.id, control);
            result.put(feature, Map.copyOf(index));
        });
        return result;
    }

    public static float number(Feature feature, String id) { return value(feature, id).getAsFloat(); }
    public static int integer(Feature feature, String id) { return value(feature, id).getAsInt(); }
    public static boolean flag(Feature feature, String id) { return value(feature, id).getAsBoolean(); }
    public static String text(Feature feature, String id) { return value(feature, id).getAsString(); }
    public static int color(Feature feature, String id) { return parseColor(text(feature, id)); }
    static int parseColor(String value) { return 0xff000000 | Integer.parseInt(value.substring(1), 16); }

    private static Map<Feature, List<Control>> controls() {
        Map<Feature, List<Control>> all = new EnumMap<>(Feature.class);
        for (Feature feature : Feature.values()) {
            List<Control> settings = new ArrayList<>();
            if (feature.hud()) {
                settings.add(Control.color("text", "Text color", "#FFFFFF"));
                settings.add(Control.color("background", "Background color", "#0B0910"));
                settings.add(Control.range("opacity", "Background opacity", .65f, 0, 1));
                settings.add(Control.range("fontSize", "Font size", 1, .7f, 2));
                settings.add(Control.toggle("border", "Border", true));
            }
            all.put(feature, settings);
        }
        all.get(Feature.FPS).add(Control.text("format", "Format ({fps})", "{fps} FPS"));
        append(all, Feature.CPS, Control.text("format", "Format ({left}, {right}, {total})", "{left} | {right} CPS"),
            Control.toggle("left", "Left clicks", true), Control.toggle("right", "Right clicks", true), Control.toggle("combined", "Combined CPS", false));
        append(all, Feature.KEYS, Control.color("pressed", "Pressed background", "#A855F7"),
            Control.color("released", "Released background", "#17131F"), Control.color("line", "Border color", "#393044"),
            Control.number("thickness", "Border thickness", 1, 0, 3), Control.number("spacing", "Key spacing", 2, 0, 10),
            Control.toggle("mouse", "Mouse buttons", true), Control.toggle("cps", "CPS on mouse buttons", true),
            Control.toggle("movement", "Mouse movement", false), Control.toggle("chroma", "Chroma", false),
            Control.toggle("smooth", "Smooth presses", true));
        append(all, Feature.ARMOR, Control.choice("layout", "Layout", "Horizontal", "Vertical"),
            Control.choice("durability", "Durability", "Percent", "Remaining", "Hidden"),
            Control.toggle("icons", "Item icons", true), Control.toggle("warning", "Low durability warning", true));
        append(all, Feature.POSITION, Control.toggle("coordinates", "X, Y, Z", true), Control.toggle("biome", "Biome", false),
            Control.toggle("dimension", "Dimension", false), Control.toggle("facing", "Facing", false),
            Control.choice("format", "Coordinate format", "Blocks", "Decimals"), Control.toggle("nether", "Nether conversion", false));
        append(all, Feature.CROSSHAIR, Control.color("color", "Color", "#FFFFFF"),
            Control.number("length", "Length", 4, 1, 14), Control.number("gap", "Gap", 2, 0, 10),
            Control.number("thickness", "Thickness", 1, 1, 4), Control.toggle("dot", "Center dot", false));
        append(all, Feature.SHIELD, Control.range("scale", "Shield scale", .72f, .25f, 1.5f));
        append(all, Feature.LOW_FIRE, Control.range("offset", "Vertical drop", .35f, .05f, .85f));
        append(all, Feature.HIT_COLOR, Control.color("color", "Hit color", "#B96DFF"));
        append(all, Feature.HIT_PARTICLES, Control.number("count", "Multiplier", 2, 1, 4));
        append(all, Feature.HURT_CAMERA, Control.range("tilt", "Tilt strength", .25f, 0, 2));
        append(all, Feature.DAMAGE_TINT, Control.color("color", "Tint", "#E2385B"), Control.range("opacity", "Opacity", .48f, 0, 1));
        append(all, Feature.VIEWMODEL, Control.range("x", "Horizontal position", .08f, -.5f, .5f),
            Control.range("y", "Vertical position", -.08f, -.5f, .5f), Control.range("z", "Depth", 0, -.5f, .5f),
            Control.range("scale", "Item scale", .9f, .3f, 1.6f));
        append(all, Feature.MOTION_BLUR, Control.range("amount", "Intensity", .35f, 0, .85f),
            Control.choice("quality", "Quality", "Low", "Balanced", "High"));
        append(all, Feature.FULLBRIGHT, Control.range("gamma", "Brightness", 6, 1, 15));
        append(all, Feature.ZOOM, Control.range("factor", "Zoom multiplier", 3, 1.1f, 8));
        append(all, Feature.SKIN_LAYERS, Control.range("depth", "Layer thickness", 1, .2f, 1.8f));
        append(all, Feature.BLOCK_OUTLINE, Control.color("color", "Outline color", "#C084FC"));
        append(all, Feature.FOG, Control.color("color", "Fog color", "#786397"), Control.range("distance", "Fog distance", .65f, .2f, 2));
        append(all, Feature.WEATHER, Control.choice("weather", "Weather", "Clear", "Rain", "Thunder"));
        append(all, Feature.TIME, Control.number("ticks", "Sky time (0–23999)", 6000, 0, 23999));
        append(all, Feature.GLINT, Control.color("color", "Glint color", "#C084FC"));
        append(all, Feature.LIGHTS, Control.number("radius", "Radius in blocks", 8, 2, 16));
        append(all, Feature.OLD_ANIMATIONS, Control.range("strength", "Swing strength", 1f, .2f, 2));
        append(all, Feature.PARTICLE_STYLE, Control.color("color", "Particle color", "#C084FC"), Control.range("opacity", "Opacity", 1, .1f, 1));
        append(all, Feature.CULLING, Control.number("distance", "Start culling beyond blocks", 18, 12, 80));
        append(all, Feature.DYNAMIC_FPS, Control.number("fps", "Idle FPS", 24, 5, 100), Control.number("delay", "Idle delay (seconds)", 30, 5, 600));
        append(all, Feature.PARTICLE_OPT, Control.number("distance", "Particle visibility distance", 32, 6, 96));
        append(all, Feature.BACKGROUND_FPS, Control.number("fps", "Unfocused FPS", 20, 5, 100));
        append(all, Feature.ENTITY_DISTANCE, Control.number("distance", "Maximum entity distance", 56, 12, 128));
        append(all, Feature.PARTICLE_LIMIT, Control.number("count", "New particles per tick", 120, 10, 1000));
        append(all, Feature.TIMESTAMPS, Control.choice("format", "Time format", "24-hour", "12-hour"));
        append(all, Feature.DISCORD, Control.text("appId", "Discord application ID", ""));
        append(all, Feature.INVENTORY_SCALE, Control.number("scale", "Inventory GUI scale", 2, 1, 6));
        return all;
    }

    private static void append(Map<Feature, List<Control>> all, Feature feature, Control... controls) {
        all.get(feature).addAll(List.of(controls));
    }

    static void reset(Feature feature) {
        active.modules.put(feature.id(), defaults(feature));
        save();
    }

    static void resetHud() {
        for (Feature feature : Feature.values()) {
            if (feature.hud()) {
                ModuleState target = module(feature);
                ModuleState defaults = defaults(feature);
                target.x = defaults.x;
                target.y = defaults.y;
                target.scale = 1f;
            }
        }
        save();
    }

    private static ModuleState defaults(Feature feature) {
        ModuleState settings = new ModuleState();
        settings.enabled = feature == Feature.FPS || feature == Feature.CPS || feature == Feature.KEYS || feature == Feature.ARMOR || feature == Feature.POSITION
            || feature == Feature.NOTIFICATIONS || feature == Feature.SCREENSHOTS;
        settings.x = feature == Feature.ARMOR ? .98f : feature.ordinal() < 9 ? .02f : .98f;
        settings.y = switch (feature) {
            case ARMOR -> .78f;
            case KEYS -> .34f;
            case POSITION -> .67f;
            default -> .04f + feature.ordinal() % 9 * .09f;
        };
        if (feature == Feature.KEYS) settings.keys = defaultKeys();
        return settings;
    }

    static ArrayList<KeyTile> defaultKeys() {
        return new ArrayList<>(List.of(
            new KeyTile(GLFW.GLFW_KEY_W, "W", 23, 0, 21, 18),
            new KeyTile(GLFW.GLFW_KEY_A, "A", 0, 20, 21, 18),
            new KeyTile(GLFW.GLFW_KEY_S, "S", 23, 20, 21, 18),
            new KeyTile(GLFW.GLFW_KEY_D, "D", 46, 20, 21, 18),
            new KeyTile(-100, "LMB", 0, 40, 32, 23),
            new KeyTile(-101, "RMB", 34, 40, 33, 23),
            new KeyTile(GLFW.GLFW_KEY_SPACE, "Space", 0, 65, 67, 14)
        ));
    }

    static boolean validKey(int key) { return key == -1 || key >= 32 && key <= GLFW.GLFW_KEY_LAST || key <= -100 && key >= -107; }

    private static Data load() {
        try {
            return Files.isRegularFile(ACTIVE) ? read(ACTIVE) : normalize(new Data());
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("Could not load the Eclipe gameplay configuration", e);
            return normalize(new Data());
        }
    }

    private static Data read(Path path) throws IOException {
        if (Files.size(path) > FILE_LIMIT) throw new IOException("Configuration exceeds 256 KiB");
        Data decoded = GSON.fromJson(Files.readString(path), Data.class);
        if (decoded == null) throw new IOException("Configuration is empty");
        return normalize(decoded);
    }

    private static Data normalize(Data data) {
        if (data.global == null) data.global = new Global();
        var global = data.global;
        global.opacity = bound(global.opacity, .94f, .45f, 1f);
        global.animation = bound(global.animation, 1f, 0f, 2f);
        if (!validKey(global.hubKey) || global.hubKey == -1) global.hubKey = GLFW.GLFW_KEY_RIGHT_SHIFT;
        if (global.accent == null || !COLOR.matcher(global.accent).matches()) global.accent = "#A855F7";
        if (!"Uniform".equals(global.font) && !"Minecraft".equals(global.font)) global.font = "Minecraft";
        Map<String, ModuleState> cleaned = new HashMap<>();
        for (Feature feature : Feature.values()) {
            ModuleState settings = data.modules == null ? null : data.modules.get(feature.id());
            ModuleState initial = defaults(feature);
            if (settings == null) settings = initial;
            settings.x = bound(settings.x, initial.x, 0, 1);
            settings.y = bound(settings.y, initial.y, 0, 1);
            settings.scale = bound(settings.scale, 1f, .4f, 3f);
            if (!validKey(settings.key)) settings.key = -1;
            Map<String, JsonPrimitive> values = new HashMap<>();
            if (settings.values != null) {
                for (Control control : settings(feature)) {
                    JsonPrimitive entry = settings.values.get(control.id);
                    if (entry != null) values.put(control.id, control.validate(entry));
                }
            }
            settings.values = values;
            if (feature == Feature.KEYS) {
                if (settings.keys == null) settings.keys = defaultKeys();
                settings.keys = new ArrayList<>(settings.keys.stream().filter(key -> key != null && validKey(key.code) && key.code != -1).limit(30).toList());
                for (KeyTile key : settings.keys) {
                    key.label = key.label == null ? "" : key.label.substring(0, Math.min(key.label.length(), 18));
                    key.x = Math.clamp(key.x, 0, 220);
                    key.y = Math.clamp(key.y, 0, 160);
                    key.width = Math.clamp(key.width, 12, 80);
                    key.height = Math.clamp(key.height, 10, 50);
                }
            } else settings.keys = null;
            cleaned.put(feature.id(), settings);
        }
        data.modules = cleaned;
        data.friends = data.friends == null ? new ArrayList<>() : new ArrayList<>(data.friends.stream()
            .filter(name -> name != null && name.matches("[a-zA-Z0-9_]{1,16}")).distinct().limit(100).toList());
        data.waypoints = data.waypoints == null ? new ArrayList<>() : new ArrayList<>(data.waypoints.stream()
            .filter(w -> w != null && w.name != null && w.name.length() <= 40 && w.world != null && w.dimension != null
                && Double.isFinite(w.x) && Double.isFinite(w.y) && Double.isFinite(w.z)).limit(100).toList());
        return data;
    }

    private static float bound(float value, float fallback, float min, float max) {
        return Float.isFinite(value) ? Math.clamp(value, min, max) : fallback;
    }

    static boolean save() {
        try {
            write(ACTIVE, active);
            return true;
        } catch (IOException e) {
            LOGGER.warn("Could not save the Eclipe gameplay configuration", e);
            return false;
        }
    }

    static void saveProfile(String name) throws IOException { write(profilePath(name), active); }

    static void loadProfile(String name) throws IOException { importFile(profilePath(name)); }

    static void importFile(Path path) throws IOException {
        Data next = read(path);
        write(ACTIVE, next);
        active = next;
        GameplayClient.restoreHubKey();
    }

    static void resetAll() throws IOException {
        Data next = normalize(new Data());
        write(ACTIVE, next);
        active = next;
        GameplayClient.restoreHubKey();
    }

    static Path profileDirectory() throws IOException {
        Files.createDirectories(PROFILES);
        return PROFILES;
    }

    static List<String> profiles() throws IOException {
        try (var paths = Files.list(profileDirectory())) {
            return paths.filter(Files::isRegularFile).map(path -> path.getFileName().toString())
                .filter(name -> name.endsWith(".json")).map(name -> name.substring(0, name.length() - 5))
                .filter(name -> PROFILE_NAME.matcher(name).matches()).sorted(Comparator.naturalOrder()).toList();
        }
    }

    private static Path profilePath(String name) throws IOException {
        if (!PROFILE_NAME.matcher(name).matches()) throw new IOException("Use 1–40 letters, digits, underscores or dashes");
        return profileDirectory().resolve(name + ".json");
    }

    static void write(Path path, Object data) throws IOException {
        Files.createDirectories(path.getParent());
        Path temp = Files.createTempFile(path.getParent(), "eclipe-", ".tmp");
        try {
            Files.writeString(temp, GSON.toJson(data));
            try {
                Files.move(temp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private ClientSettings() { }
}
