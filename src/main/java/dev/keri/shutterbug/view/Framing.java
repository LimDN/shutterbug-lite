package dev.keri.shutterbug.view;

import dev.keri.shutterbug.camera.CameraSpec;
import java.util.Locale;

/**
 * The dials the player turns while looking through the camera: focal length, light, grain, frame, and
 * whether creatures belong in the picture.
 * Deliberately free of Bukkit types so the whole aiming model can be tested offline.
 */
public final class Framing {

    public enum Dial {
        FOCAL, LIGHT, GRAIN, FRAME, ENTITIES, COLOUR
    }

    /** One dial: its parallel value/label tracks and where the pointer currently sits. */
    public static final class Track {

        private final String title;
        private final double[] numbers;
        private final String[] texts;
        private final String[] labels;
        private int index;

        Track(String title, double[] numbers, String[] texts, String[] labels, int start) {
            this.title = title;
            this.numbers = numbers == null ? new double[0] : numbers;
            this.texts = texts == null ? new String[0] : texts;
            this.labels = labels == null ? new String[0] : labels;
            this.index = clampStart(start);
        }

        private int clampStart(int wanted) {
            int size = size();
            if (size == 0) {
                return 0;
            }
            return Math.max(0, Math.min(size - 1, wanted));
        }

        public int size() {
            return Math.max(numbers.length, texts.length);
        }

        public int index() {
            return index;
        }

        public String title() {
            return title;
        }

        public void step() {
            int size = size();
            if (size > 0) {
                index = (index + 1) % size;
            }
        }

        public void stepBack() {
            int size = size();
            if (size > 0) {
                index = (index + size - 1) % size;
            }
        }

        void seek(int wanted) {
            index = clampStart(wanted);
        }

        public double number() {
            return numbers.length == 0 ? 0.0 : numbers[Math.min(index, numbers.length - 1)];
        }

        public String text() {
            return texts.length == 0 ? null : texts[Math.min(index, texts.length - 1)];
        }

        /** What the player reads on the action bar: a friendly label when configured, else the raw value. */
        public String describe() {
            if (index < labels.length && labels[index] != null && !labels[index].isEmpty()) {
                return labels[index];
            }
            if (texts.length > 0) {
                return String.valueOf(text());
            }
            double value = number();
            if (Math.abs(value - Math.rint(value)) < 0.0001 && Math.abs(value) < 1000) {
                return String.format(Locale.ROOT, "%.0f", value);
            }
            return String.format(Locale.ROOT, "%.2f", value);
        }
    }

    private final Track focal;
    private final Track light;
    private final Track grain;
    private final Track frame;
    private final Track entities;
    private final Track colour;
    private Dial dial = Dial.FOCAL;

    public Framing(Track focal, Track light, Track grain, Track frame, Track entities, Track colour) {
        this.focal = focal;
        this.light = light;
        this.grain = grain;
        this.frame = frame;
        this.entities = entities;
        this.colour = colour;
    }

    public Dial dial() {
        return dial;
    }

    public Track track(Dial which) {
        return switch (which) {
            case FOCAL -> focal;
            case LIGHT -> light;
            case GRAIN -> grain;
            case FRAME -> frame;
            case ENTITIES -> entities;
            case COLOUR -> colour;
        };
    }

    /**
     * The movement keys, all of them doing the same thing: walk the highlight to the next dial.
     * Values belong to the mouse, so a player can hunt for a setting without changing it by accident.
     */
    public void nextDial() {
        dial = at((dial.ordinal() + 1) % Dial.values().length);
    }

    public void previousDial() {
        Dial[] all = Dial.values();
        dial = at((dial.ordinal() + all.length - 1) % all.length);
    }

    private static Dial at(int ordinal) {
        return Dial.values()[ordinal];
    }

    /** Left mouse button: the value under the lit dial. */
    public void step() {
        track(dial).step();
    }

    public void stepBack() {
        track(dial).stepBack();
    }

    public double fov() {
        return focal.number();
    }

    public double exposure() {
        return light.number() <= 0 ? 1.0 : light.number();
    }

    public int pixelSize() {
        return Math.max(1, Math.min(4, (int) Math.rint(grain.number())));
    }

    public String frame() {
        String text = frame.text();
        return text == null || text.isEmpty() ? "white" : text;
    }

    /** Whether the mobs and players in frame get drawn. */
    public boolean entities() {
        return entities.number() >= 0.5;
    }

    /** Whether the print keeps its colour or comes out black and white. */
    public boolean colour() {
        return colour.number() >= 0.5;
    }

    /** Folds the dial positions onto a base camera, which is how a shot inherits what the player chose. */
    public CameraSpec apply(CameraSpec base) {
        return base.with("fov", fov())
                .with("exposure", exposure())
                .with("pixel_size", pixelSize())
                .with("frame", frame())
                .with("entities", entities())
                .with("colour", colour());
    }

    /**
     * The dial the movement keys are currently on. It is the only one the player is shown: the full strip
     * ran off the edge of the screen once the labels were in English, and the rest are a key press away.
     */
    public Track lit() {
        return track(dial);
    }

    /** Builds the model from config-shaped arrays; every dial keeps its own pointer. */
    public static Framing of(String[] titles, double[] fovs, String[] focalLabels, double[] exposures,
                             String[] lightLabels, int[] grains, String[] grainLabels, String[] frames,
                             String[] frameLabels, Dial start) {
        return of(titles, fovs, focalLabels, exposures, lightLabels, grains, grainLabels, frames, frameLabels,
                new double[] {0.0, 1.0}, new String[0], 1.0, new double[] {0.0, 1.0}, new String[0], 1.0, start);
    }

    public static Framing of(String[] titles, double[] fovs, String[] focalLabels, double[] exposures,
                             String[] lightLabels, int[] grains, String[] grainLabels, String[] frames,
                             String[] frameLabels, double[] entities, String[] entityLabels, double entityDefault,
                             Dial start) {
        return of(titles, fovs, focalLabels, exposures, lightLabels, grains, grainLabels, frames, frameLabels,
                entities, entityLabels, entityDefault, new double[] {0.0, 1.0}, new String[0], 1.0, start);
    }

    /**
     * @param colours the on/off values of the colour dial, usually {@code [0, 1]}
     * @param colourDefault which of those values a fresh framing session opens on
     */
    /**
     * @param entities the on/off values of the creature dial, usually {@code [0, 1]}
     * @param entityDefault which of those values a fresh framing session opens on
     */
    public static Framing of(String[] titles, double[] fovs, String[] focalLabels, double[] exposures,
                             String[] lightLabels, int[] grains, String[] grainLabels, String[] frames,
                             String[] frameLabels, double[] entities, String[] entityLabels, double entityDefault,
                             double[] colours, String[] colourLabels, double colourDefault, Dial start) {
        double[] grainNumbers = new double[grains.length];
        for (int i = 0; i < grains.length; i++) {
            grainNumbers[i] = grains[i];
        }
        Framing out = new Framing(
                new Track(title(titles, 0), fovs, null, focalLabels, fovs.length == 0 ? 0 : fovs.length / 2),
                new Track(title(titles, 1), exposures, null, lightLabels, indexOf(exposures, 1.0)),
                new Track(title(titles, 2), grainNumbers, null, grainLabels, 0),
                new Track(title(titles, 3), null, frames, frameLabels, 0),
                new Track(title(titles, 4), entities, null, entityLabels, indexOf(entities, entityDefault)),
                new Track(title(titles, 5), colours, null, colourLabels, indexOf(colours, colourDefault)));
        out.dial = start == null ? Dial.FOCAL : start;
        return out;
    }

    private static String title(String[] titles, int at) {
        return titles != null && at < titles.length ? titles[at] : "";
    }

    /** Moves every pointer at once, which is how a camera reopens on the settings it was closed with. */
    public void seek(int[] positions) {
        if (positions == null) {
            return;
        }
        Dial[] all = Dial.values();
        for (int i = 0; i < all.length && i < positions.length; i++) {
            track(all[i]).seek(positions[i]);
        }
    }

    /** Where each pointer sits, in dial order, ready to be written back onto the camera. */
    public int[] positions() {
        Dial[] all = Dial.values();
        int[] out = new int[all.length];
        for (int i = 0; i < all.length; i++) {
            out[i] = track(all[i]).index();
        }
        return out;
    }

    private static int indexOf(double[] values, double wanted) {
        for (int i = 0; i < values.length; i++) {
            if (Math.abs(values[i] - wanted) < 0.0001) {
                return i;
            }
        }
        return 0;
    }
}
