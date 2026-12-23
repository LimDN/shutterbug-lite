package dev.keri.shutterbug.camera;

/** Photo parameters a camera item declares. Config supplies defaults, item NBT can override them. */
public record CameraSpec(String id,
                         double fov,
                         int pixelSize,
                         int reach,
                         int cooldownSeconds,
                         int developTicks,
                         String frame,
                         double exposure,
                         boolean entities,
                         boolean colour) {

    public CameraSpec(String id, double fov, int pixelSize, int reach, int cooldownSeconds, int developTicks,
                      String frame) {
        this(id, fov, pixelSize, reach, cooldownSeconds, developTicks, frame, 1.0, true, true);
    }

    public CameraSpec(String id, double fov, int pixelSize, int reach, int cooldownSeconds, int developTicks,
                      String frame, double exposure) {
        this(id, fov, pixelSize, reach, cooldownSeconds, developTicks, frame, exposure, true, true);
    }

    public CameraSpec(String id, double fov, int pixelSize, int reach, int cooldownSeconds, int developTicks,
                      String frame, double exposure, boolean entities) {
        this(id, fov, pixelSize, reach, cooldownSeconds, developTicks, frame, exposure, entities, true);
    }

    public CameraSpec with(String key, Object value) {
        return switch (key) {
            case "fov" -> new CameraSpec(id, asDouble(value, fov), pixelSize, reach, cooldownSeconds, developTicks,
                    frame, exposure, entities, colour);
            case "pixel_size" -> new CameraSpec(id, fov, Math.max(1, Math.min(4, asInt(value, pixelSize))),
                    reach, cooldownSeconds, developTicks, frame, exposure, entities, colour);
            case "reach" -> new CameraSpec(id, fov, pixelSize, Math.max(8, Math.min(192, asInt(value, reach))),
                    cooldownSeconds, developTicks, frame, exposure, entities, colour);
            case "cooldown" -> new CameraSpec(id, fov, pixelSize, reach, Math.max(0, asInt(value, cooldownSeconds)),
                    developTicks, frame, exposure, entities, colour);
            case "develop_ticks" -> new CameraSpec(id, fov, pixelSize, reach, cooldownSeconds,
                    Math.max(0, Math.min(200, asInt(value, developTicks))), frame, exposure, entities, colour);
            case "frame" -> new CameraSpec(id, fov, pixelSize, reach, cooldownSeconds, developTicks,
                    value == null ? frame : String.valueOf(value), exposure, entities, colour);
            case "exposure" -> new CameraSpec(id, fov, pixelSize, reach, cooldownSeconds, developTicks, frame,
                    Math.max(0.2, Math.min(3.0, asDouble(value, exposure))), entities, colour);
            case "entities" -> new CameraSpec(id, fov, pixelSize, reach, cooldownSeconds, developTicks, frame,
                    exposure, asBoolean(value, entities), colour);
            case "colour" -> new CameraSpec(id, fov, pixelSize, reach, cooldownSeconds, developTicks, frame,
                    exposure, entities, asBoolean(value, colour));
            default -> this;
        };
    }

    private static boolean asBoolean(Object value, boolean fallback) {
        if (value instanceof Boolean flag) {
            return flag.booleanValue();
        }
        if (value instanceof Number number) {
            return number.intValue() != 0;
        }
        if (value == null) {
            return fallback;
        }
        String text = String.valueOf(value);
        if (text.equalsIgnoreCase("true") || text.equalsIgnoreCase("on") || text.equals("1")) {
            return true;
        }
        return text.equalsIgnoreCase("false") || text.equalsIgnoreCase("off") || text.equals("0")
                ? false : fallback;
    }

    private static double asDouble(Object value, double fallback) {
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        try {
            return Double.parseDouble(String.valueOf(value));
        } catch (RuntimeException ex) {
            return fallback;
        }
    }

    private static int asInt(Object value, int fallback) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(value));
        } catch (RuntimeException ex) {
            return fallback;
        }
    }
}
