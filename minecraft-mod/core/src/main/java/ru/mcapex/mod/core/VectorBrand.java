package ru.mcapex.mod.core;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The same small SVG polygon source is used by Chromium and the Minecraft renderer. */
public final class VectorBrand {
    private final List<Path2D> shapes = new ArrayList<Path2D>();
    private final List<Color> colors = new ArrayList<Color>();
    public VectorBrand(String svg) {
        if (svg.length() > 8192) throw new IllegalArgumentException("Brand asset too large");
        Matcher matcher = Pattern.compile("<polygon\\s+fill=\"(#[a-fA-F0-9]{6})\"\\s+points=\"([0-9.,\\s-]+)\"\\s*/>").matcher(svg);
        while (matcher.find()) {
            String[] points = matcher.group(2).trim().split("[\\s,]+");
            if (points.length < 6 || points.length > 128 || points.length % 2 != 0) throw new IllegalArgumentException("Invalid brand polygon");
            Path2D.Float shape = new Path2D.Float();
            for (int i = 0; i < points.length; i += 2) {
                float x = Float.parseFloat(points[i]), y = Float.parseFloat(points[i + 1]);
                if (x < 0 || x > 64 || y < 0 || y > 64) throw new IllegalArgumentException("Brand polygon outside viewBox");
                if (i == 0) shape.moveTo(x, y); else shape.lineTo(x, y);
            }
            shape.closePath(); shapes.add(shape); colors.add(Color.decode(matcher.group(1)));
        }
        if (shapes.isEmpty() || shapes.size() > 16) throw new IllegalArgumentException("Missing brand polygons");
    }
    public BufferedImage render(int pixels, boolean compact) {
        if (pixels < 8 || pixels > 1024) throw new IllegalArgumentException("Invalid logo size");
        int oversample = pixels < 64 ? 4 : 2;
        BufferedImage high = new BufferedImage(pixels * oversample, pixels * oversample, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = high.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.scale(pixels * oversample / 64d, pixels * oversample / 64d);
        for (int i = 0; i < shapes.size(); i++) { g.setColor(compact ? Color.WHITE : colors.get(i)); g.fill(shapes.get(i)); }
        g.dispose();
        BufferedImage image = new BufferedImage(pixels, pixels, BufferedImage.TYPE_INT_ARGB);
        g = image.createGraphics();g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);g.drawImage(high, 0, 0, pixels, pixels, null);g.dispose();return image;
    }
}
